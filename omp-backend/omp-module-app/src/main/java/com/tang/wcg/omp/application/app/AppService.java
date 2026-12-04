package com.tang.wcg.omp.application.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.omp.application.AppErrorCode;
import com.tang.wcg.omp.application.instance.AppInstance;
import com.tang.wcg.omp.application.instance.AppInstanceMapper;
import com.tang.wcg.omp.application.version.AppVersion;
import com.tang.wcg.omp.application.version.AppVersionMapper;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.util.CommandGuard;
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

    @Transactional(rollbackFor = Exception.class)
    public Long create(AppCreateRequest request) {
        checkCodeUnique(request.appCode());
        checkCommandSafe(request.startCmdTemplate(), request.defaultJvmArgs(), request.defaultProgArgs());

        App app = new App();
        app.setAppCode(request.appCode());
        app.setAppName(request.appName());
        app.setDescription(emptyToNull(request.description()));
        app.setGroupName(emptyToNull(request.groupName()));
        app.setDefaultPort(request.defaultPort());
        app.setStartCmdTemplate(StringUtils.hasText(request.startCmdTemplate())
                ? request.startCmdTemplate().trim() : DEFAULT_START_CMD);
        app.setDefaultJvmArgs(emptyToNull(request.defaultJvmArgs()));
        app.setDefaultProgArgs(emptyToNull(request.defaultProgArgs()));
        app.setEnvJson(emptyToNull(request.envJson()));
        app.setTags(emptyToNull(request.tags()));
        appMapper.insert(app);
        return app.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, AppUpdateRequest request) {
        App app = getByIdOrThrow(id);
        checkCommandSafe(request.startCmdTemplate(), request.defaultJvmArgs(), request.defaultProgArgs());

        App update = new App();
        update.setId(app.getId());
        update.setAppName(request.appName());
        update.setDescription(emptyToNull(request.description()));
        update.setGroupName(emptyToNull(request.groupName()));
        update.setDefaultPort(request.defaultPort());
        update.setStartCmdTemplate(StringUtils.hasText(request.startCmdTemplate())
                ? request.startCmdTemplate().trim() : DEFAULT_START_CMD);
        update.setDefaultJvmArgs(emptyToNull(request.defaultJvmArgs()));
        update.setDefaultProgArgs(emptyToNull(request.defaultProgArgs()));
        update.setEnvJson(emptyToNull(request.envJson()));
        update.setTags(emptyToNull(request.tags()));
        appMapper.updateById(update);
    }

    /** 删除服务：还有实例时拒绝，避免留下无法管理的进程 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        App app = getByIdOrThrow(id);
        Long instances = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery().eq(AppInstance::getAppId, id));
        if (instances != null && instances > 0) {
            throw new BizException(AppErrorCode.INSTANCE_EXISTS,
                    "该服务下还有 " + instances + " 个实例，请先停止并删除实例后再删除服务");
        }
        appMapper.deleteById(id);
        log.info("已删除服务 id={} code={}", id, app.getAppCode());
    }

    public AppVO detail(Long id) {
        return toVO(getByIdOrThrow(id));
    }

    public PageResult<AppVO> page(AppQuery query) {
        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        var wrapper = Wrappers.<App>lambdaQuery()
                .and(keyword != null, w -> w.like(App::getAppName, keyword).or().like(App::getAppCode, keyword))
                .eq(StringUtils.hasText(query.getGroupName()), App::getGroupName, query.getGroupName())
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

    // ---- 校验 ----

    private void checkCodeUnique(String code) {
        Long count = appMapper.selectCount(Wrappers.<App>lambdaQuery().eq(App::getAppCode, code));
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
        vo.setAppCode(app.getAppCode());
        vo.setAppName(app.getAppName());
        vo.setDescription(app.getDescription());
        vo.setGroupName(app.getGroupName());
        vo.setDefaultPort(app.getDefaultPort());
        vo.setStartCmdTemplate(app.getStartCmdTemplate());
        vo.setDefaultJvmArgs(app.getDefaultJvmArgs());
        vo.setDefaultProgArgs(app.getDefaultProgArgs());
        vo.setEnvJson(app.getEnvJson());
        vo.setTags(app.getTags());
        vo.setCreateTime(app.getCreateTime());
        vo.setUpdateTime(app.getUpdateTime());
        vo.setVersionCount(versionMapper.selectCount(
                Wrappers.<AppVersion>lambdaQuery().eq(AppVersion::getAppId, app.getId())));
        vo.setInstanceCount(instanceMapper.selectCount(
                Wrappers.<AppInstance>lambdaQuery().eq(AppInstance::getAppId, app.getId())));
        vo.setRunningCount(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getAppId, app.getId())
                .in(AppInstance::getInstStatus, AppInstance.InstanceStatus.RUNNING, AppInstance.InstanceStatus.STARTING)));
        return vo;
    }

    private static String emptyToNull(String text) {
        return StringUtils.hasText(text) ? text.trim() : null;
    }
}
