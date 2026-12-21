package com.tang.wcg.opsdeck.application.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.util.CommandGuard;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

/**
 * 服务定义（PRD FR-07）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppService {

    /**
     * 默认启动命令模板：JDK、JVM 参数、jar、端口、程序参数都可用占位符替换。
     * <p>
     * {jdk} 渲染为 JDK 根目录（JAVA_HOME），所以模板里写 {jdk}/bin/java。
     */
    public static final String DEFAULT_START_CMD =
            "{jdk}/bin/java {jvm} -jar {jar} --server.port={port} {args}";

    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final AppInstanceMapper instanceMapper;
    private final DataScopeService dataScopeService;

    @Transactional(rollbackFor = Exception.class)
    public Long create(AppCreateRequest request) {
        DataScope scope = dataScopeService.current();
        checkCodeUnique(request.serviceCode(), scope);
        checkCommandSafe(request.startCmdTemplate(), request.defaultJvmArgs(), request.defaultProgArgs());

        App app = new App();
        app.setDepartmentId(scope.departmentId());
        app.setEnvironmentId(scope.environmentId());
        app.setServiceCode(request.serviceCode());
        app.setServiceName(request.serviceName());
        app.setDefaultPort(request.defaultPort());
        app.setStartCmdTemplate(StringUtils.hasText(request.startCmdTemplate())
                ? request.startCmdTemplate().trim() : DEFAULT_START_CMD);
        app.setDefaultJvmArgs(emptyToNull(request.defaultJvmArgs()));
        app.setDefaultProgArgs(emptyToNull(request.defaultProgArgs()));
        app.setEnvJson(emptyToNull(request.envJson()));
        appMapper.insert(app);
        return app.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, AppUpdateRequest request) {
        App app = getByIdInScopeOrThrow(id);
        checkCommandSafe(request.startCmdTemplate(), request.defaultJvmArgs(), request.defaultProgArgs());

        // updateById 会跳过 null，用户清空可选参数后保存无效；这里显式 SET，允许写回 NULL
        appMapper.update(null, Wrappers.<App>lambdaUpdate()
                .eq(App::getId, app.getId())
                .set(App::getServiceName, request.serviceName())
                .set(App::getDefaultPort, request.defaultPort())
                .set(App::getStartCmdTemplate, StringUtils.hasText(request.startCmdTemplate())
                        ? request.startCmdTemplate().trim() : DEFAULT_START_CMD)
                .set(App::getDefaultJvmArgs, emptyToNull(request.defaultJvmArgs()))
                .set(App::getDefaultProgArgs, emptyToNull(request.defaultProgArgs()))
                .set(App::getEnvJson, emptyToNull(request.envJson())));
    }

    /** 删除服务：还有实例时拒绝，避免留下无法管理的进程 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        App app = getByIdInScopeOrThrow(id);
        Long instances = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery().eq(AppInstance::getServiceId, id));
        if (instances != null && instances > 0) {
            throw new BizException(AppErrorCode.INSTANCE_EXISTS,
                    "该服务下还有 " + instances + " 个实例，请先停止并删除实例后再删除服务");
        }
        Long versions = versionMapper.selectCount(Wrappers.<AppVersion>lambdaQuery().eq(AppVersion::getServiceId, id));
        if (versions != null && versions > 0) {
            throw BizException.paramError("该服务下还有 " + versions
                    + " 个版本，请先禁用并清理文件、再删除版本记录，最后删除服务");
        }
        appMapper.deleteById(id);
        log.info("已删除服务 id={} code={}", id, app.getServiceCode());
    }

    public AppVO detail(Long id) {
        return toVO(getByIdInScopeOrThrow(id));
    }

    public PageResult<AppVO> page(AppQuery query) {
        DataScope scope = dataScopeService.current();
        String code = StringUtils.hasText(query.getServiceCode()) ? query.getServiceCode().trim() : null;
        String name = StringUtils.hasText(query.getServiceName()) ? query.getServiceName().trim() : null;
        var wrapper = Wrappers.<App>lambdaQuery()
                .in(App::getDepartmentId, scope.departmentIds())
                .eq(App::getEnvironmentId, scope.environmentId())
                .eq(code != null, App::getServiceCode, code)
                .like(name != null, App::getServiceName, name)
                .orderByDesc(App::getId);
        Page<App> page = appMapper.selectPage(Page.of(query.safePageNum(), query.safePageSize()), wrapper);
        List<AppVO> list = page.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(page, list);
    }

    public App getByIdOrThrow(Long id) {
        App app = appMapper.selectById(id);
        if (app == null) {
            throw new BizException(AppErrorCode.APP_NOT_FOUND);
        }
        return app;
    }

    public App getByIdInScopeOrThrow(Long id) {
        App app = getByIdOrThrow(id);
        dataScopeService.requireInScope(app.getDepartmentId(), app.getEnvironmentId());
        return app;
    }

    // ---- 校验 ----

    private void checkCodeUnique(String code, DataScope scope) {
        Long count = appMapper.selectCount(Wrappers.<App>lambdaQuery()
                .eq(App::getServiceCode, code)
                .eq(App::getDepartmentId, scope.departmentId())
                .eq(App::getEnvironmentId, scope.environmentId()));
        if (count != null && count > 0) {
            throw new BizException(AppErrorCode.APP_CODE_DUPLICATED);
        }
    }

    /** 启动命令与参数会被写进服务器上的脚本，字符黑名单在第一道拦住命令注入（EX-17） */
    public static void checkCommandSafe(String startCmd, String jvmArgs, String progArgs) {
        checkOne(startCmd);
        checkOne(jvmArgs);
        checkOne(progArgs);
    }

    public static void checkOne(String text) {
        Optional<Character> forbidden = CommandGuard.findForbidden(text);
        if (forbidden.isPresent()) {
            throw new BizException(AppErrorCode.START_CMD_FORBIDDEN_CHAR,
                    AppErrorCode.START_CMD_FORBIDDEN_CHAR.format(CommandGuard.describe(forbidden.get())));
        }
    }

    private AppVO toVO(App app) {
        AppVO vo = new AppVO();
        vo.setId(app.getId());
        vo.setServiceCode(app.getServiceCode());
        vo.setServiceName(app.getServiceName());
        vo.setDefaultPort(app.getDefaultPort());
        vo.setStartCmdTemplate(app.getStartCmdTemplate());
        vo.setDefaultJvmArgs(app.getDefaultJvmArgs());
        vo.setDefaultProgArgs(app.getDefaultProgArgs());
        vo.setEnvJson(app.getEnvJson());
        vo.setCreateTime(app.getCreateTime());
        vo.setUpdateTime(app.getUpdateTime());
        vo.setVersionCount(versionMapper.selectCount(
                Wrappers.<AppVersion>lambdaQuery().eq(AppVersion::getServiceId, app.getId())));
        vo.setInstanceCount(instanceMapper.selectCount(
                Wrappers.<AppInstance>lambdaQuery().eq(AppInstance::getServiceId, app.getId())));
        vo.setRunningCount(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getServiceId, app.getId())
                .in(AppInstance::getInstStatus, AppInstance.InstanceStatus.RUNNING, AppInstance.InstanceStatus.STARTING)));
        return vo;
    }

    private static String emptyToNull(String text) {
        return StringUtils.hasText(text) ? text.trim() : null;
    }
}
