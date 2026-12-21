package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.app.AppService;
import com.tang.wcg.opsdeck.application.release.ReleaseRecord;
import com.tang.wcg.opsdeck.application.release.ReleaseRecordService;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.util.CommandGuard;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 实例管理（PRD FR-09、FR-10、FR-12、FR-15）。
 * <p>
 * 启停是异步的：远程操作最长要等 60 秒确认进程，接口立即返回，前端按状态轮询。
 * 每次操作都写发布记录与实例状态，页面能看出「谁在什么时候把哪个实例停了」。
 */
@Slf4j
@Service
public class InstanceService {

    private final AppInstanceMapper instanceMapper;
    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final ServerMapper serverMapper;
    private final AppService appService;
    private final RemoteChannelFactory channelFactory;
    private final InstanceOperator operator;
    private final JdkResolver jdkResolver;
    private final ReleaseRecordService releaseService;
    private final DataScopeService dataScopeService;
    private final ThreadPoolTaskExecutor executor;

    public InstanceService(AppInstanceMapper instanceMapper,
                           AppMapper appMapper,
                           AppVersionMapper versionMapper,
                           ServerMapper serverMapper,
                           AppService appService,
                           RemoteChannelFactory channelFactory,
                           InstanceOperator operator,
                           JdkResolver jdkResolver,
                           ReleaseRecordService releaseService,
                           DataScopeService dataScopeService,
                           @Qualifier(ExecutorConfig.INSTANCE_OP_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.instanceMapper = instanceMapper;
        this.appMapper = appMapper;
        this.versionMapper = versionMapper;
        this.serverMapper = serverMapper;
        this.appService = appService;
        this.channelFactory = channelFactory;
        this.operator = operator;
        this.jdkResolver = jdkResolver;
        this.releaseService = releaseService;
        this.dataScopeService = dataScopeService;
        this.executor = executor;
    }

    // ---------------- 查询 ----------------

    public PageResult<AppInstanceVO> page(InstanceQuery query) {
        DataScope scope = dataScopeService.current();
        var wrapper = Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(query.getServiceId() != null, AppInstance::getServiceId, query.getServiceId())
                .eq(query.getServerId() != null, AppInstance::getServerId, query.getServerId())
                .eq(query.getStatus() != null, AppInstance::getInstStatus, query.getStatus());

        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            List<Long> appIds = appMapper.selectList(Wrappers.<App>lambdaQuery()
                            .in(App::getDepartmentId, scope.departmentIds())
                            .eq(App::getEnvironmentId, scope.environmentId())
                            .and(w -> w.like(App::getServiceName, keyword).or().like(App::getServiceCode, keyword)))
                    .stream().map(App::getId).toList();
            List<Long> serverIds = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                            .in(Server::getDepartmentId, scope.departmentIds())
                            .eq(Server::getEnvironmentId, scope.environmentId())
                            .and(w -> w.like(Server::getServerName, keyword).or().like(Server::getHostIp, keyword)))
                    .stream().map(Server::getId).toList();
            if (appIds.isEmpty() && serverIds.isEmpty()) {
                return PageResult.empty();
            }
            wrapper.and(w -> {
                if (!appIds.isEmpty()) {
                    w.in(AppInstance::getServiceId, appIds);
                }
                if (!serverIds.isEmpty()) {
                    if (!appIds.isEmpty()) {
                        w.or();
                    }
                    w.in(AppInstance::getServerId, serverIds);
                }
            });
        }
        wrapper.orderByDesc(AppInstance::getId);

        Page<AppInstance> page = instanceMapper.selectPage(Page.of(query.safePageNum(), query.safePageSize()), wrapper);
        return PageResult.of(page, toVOList(page.getRecords()));
    }

    public List<AppInstanceVO> listByService(Long serviceId) {
        DataScope scope = dataScopeService.current();
        return toVOList(instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getServiceId, serviceId)
                .orderByAsc(AppInstance::getServerId, AppInstance::getPort)));
    }

    public List<AppInstanceVO> listByServer(Long serverId) {
        DataScope scope = dataScopeService.current();
        return toVOList(instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getServerId, serverId)
                .orderByAsc(AppInstance::getPort)));
    }

    public AppInstanceVO detail(Long id) {
        return toVOList(List.of(getByIdInScopeOrThrow(id))).get(0);
    }

    public AppInstance getByIdOrThrow(Long id) {
        AppInstance instance = instanceMapper.selectById(id);
        if (instance == null) {
            throw new BizException(AppErrorCode.INSTANCE_NOT_FOUND);
        }
        return instance;
    }

    public AppInstance getByIdInScopeOrThrow(Long id) {
        AppInstance instance = getByIdOrThrow(id);
        dataScopeService.requireInScope(instance.getDepartmentId(), instance.getEnvironmentId());
        return instance;
    }

    /**
     * 可回滚的历史版本：该服务下已启用、且不是当前版本的版本，按上传时间倒序。
     * 查询放在这里而不是 Controller，接口层不碰 Mapper。
     */
    public List<AppVersion> rollbackTargets(Long id) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        return versionMapper.selectList(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getServiceId, instance.getServiceId())
                .eq(AppVersion::getEnabled, true)
                .ne(instance.getVersionId() != null, AppVersion::getId, instance.getVersionId())
                .orderByDesc(AppVersion::getId));
    }

    // ---------------- 配置 ----------------

    /** 编辑实例的启动配置。启动命令与参数仍走字符黑名单（EX-17）。 */
    @Transactional(rollbackFor = Exception.class)
    public void updateConfig(Long id, InstanceConfigRequest request) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        AppService.checkOne(request.startCmd());
        AppService.checkOne(request.jvmArgs());
        AppService.checkOne(request.progArgs());

        // 显式 SET 才能把可选参数清空；updateById 会跳过 null 字段
        var update = Wrappers.<AppInstance>lambdaUpdate()
                .eq(AppInstance::getId, id)
                .set(AppInstance::getStartCmd,
                        StringUtils.hasText(request.startCmd()) ? request.startCmd().trim() : null)
                .set(AppInstance::getJvmArgs,
                        StringUtils.hasText(request.jvmArgs()) ? request.jvmArgs().trim() : null)
                .set(AppInstance::getProgArgs,
                        StringUtils.hasText(request.progArgs()) ? request.progArgs().trim() : null)
                .set(AppInstance::getEnvJson,
                        StringUtils.hasText(request.envJson()) ? request.envJson().trim() : null);
        if (StringUtils.hasText(request.jdkPath())) {
            Server server = getServer(instance.getServerId());
            update.set(AppInstance::getJdkPath, jdkResolver.resolve(server, request.jdkPath()));
        }
        instanceMapper.update(null, update);
    }

    // ---------------- 启停 ----------------

    public void start(Long id) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        if (instance.getInstStatus() == AppInstance.InstanceStatus.RUNNING
                || instance.getInstStatus() == AppInstance.InstanceStatus.STARTING) {
            throw new BizException(AppErrorCode.INSTANCE_ALREADY_RUNNING);
        }
        patchStatus(id, AppInstance.InstanceStatus.STARTING);
        executor.execute(() -> doStart(instance, true));
    }

    public void stop(Long id) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        if (instance.getInstStatus() == AppInstance.InstanceStatus.STOPPED) {
            throw new BizException(AppErrorCode.INSTANCE_NOT_RUNNING);
        }
        patchStatus(id, AppInstance.InstanceStatus.STOPPING);
        executor.execute(() -> doStop(instance));
    }

    public void restart(Long id) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        patchStatus(id, AppInstance.InstanceStatus.STOPPING);
        executor.execute(() -> {
            if (!doStop(instance)) {
                return;
            }
            patchStatus(id, AppInstance.InstanceStatus.STARTING);
            doStart(instance, true);
        });
    }

    /**
     * 批量启停：逐实例执行并反馈结果，一个失败不影响其他（PRD FR-12）。
     */
    public BatchResult batch(String action, List<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            throw BizException.paramError("请选择要操作的实例");
        }
        if (instanceIds.size() > 100) {
            throw BizException.paramError("单次最多操作 100 个实例");
        }
        List<String> accepted = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        for (Long id : instanceIds) {
            try {
                AppInstance instance = getByIdInScopeOrThrow(id);
                switch (action == null ? "" : action.toUpperCase(java.util.Locale.ROOT)) {
                    case "START" -> {
                        if (instance.getInstStatus() == AppInstance.InstanceStatus.RUNNING) {
                            rejected.add("端口 " + instance.getPort() + " 已在运行");
                            continue;
                        }
                        start(id);
                    }
                    case "STOP" -> {
                        if (instance.getInstStatus() == AppInstance.InstanceStatus.STOPPED) {
                            rejected.add("端口 " + instance.getPort() + " 已是停止状态");
                            continue;
                        }
                        stop(id);
                    }
                    case "RESTART" -> restart(id);
                    default -> throw BizException.paramError("不支持的操作：" + action);
                }
                accepted.add("端口 " + instance.getPort());
            } catch (BizException e) {
                rejected.add(e.getMessage());
            }
        }
        return new BatchResult(accepted.size(), rejected);
    }

    // ---------------- 纳管 ----------------

    /** 纳管存量实例：登记已在运行的 jar，不重新部署（PRD FR-15）。 */
    @Transactional(rollbackFor = Exception.class)
    public Long adopt(InstanceAdoptRequest request) {
        Server server = getServer(request.serverId());
        App app = appService.getByIdOrThrow(request.serviceId());
        dataScopeService.requireInScope(server.getDepartmentId(), server.getEnvironmentId());
        dataScopeService.requireInScope(app.getDepartmentId(), app.getEnvironmentId());
        if (!java.util.Objects.equals(app.getDepartmentId(), server.getDepartmentId())
                || !java.util.Objects.equals(app.getEnvironmentId(), server.getEnvironmentId())) {
            throw new BizException(com.tang.wcg.opsdeck.system.SystemErrorCode.CONTEXT_FORBIDDEN,
                    "服务与服务器不在同一部门+环境");
        }
        if (!PathUtil.isSafeAbsolutePath(request.installDir())) {
            throw BizException.paramError("安装目录必须是安全的绝对路径");
        }
        if (request.versionId() != null) {
            AppVersion version = versionMapper.selectById(request.versionId());
            if (version == null
                    || !java.util.Objects.equals(version.getServiceId(), app.getId())
                    || !java.util.Objects.equals(version.getDepartmentId(), app.getDepartmentId())
                    || !java.util.Objects.equals(version.getEnvironmentId(), app.getEnvironmentId())) {
                throw BizException.paramError("版本不存在或不属于该服务");
            }
        }
        Long samePort = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getServerId, request.serverId())
                .eq(AppInstance::getPort, request.port()));
        if (samePort != null && samePort > 0) {
            throw BizException.paramError("该服务器上端口 " + request.port() + " 已被其他实例占用");
        }
        AppService.checkOne(request.startCmd());
        AppService.checkOne(request.jvmArgs());
        AppService.checkOne(request.progArgs());
        String jdkPath = jdkResolver.resolve(server, request.jdkPath());

        boolean running;
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            running = operator.isRunning(channel, request.installDir());
        }
        if (!running) {
            throw BizException.paramError("该目录下没有检测到正在运行的进程，请确认安装目录与端口后重试");
        }

        AppInstance instance = new AppInstance();
        instance.setDepartmentId(server.getDepartmentId());
        instance.setEnvironmentId(server.getEnvironmentId());
        instance.setServiceId(app.getId());
        instance.setServerId(server.getId());
        instance.setVersionId(request.versionId());
        instance.setJdkPath(jdkPath);
        instance.setPort(request.port());
        instance.setInstStatus(AppInstance.InstanceStatus.RUNNING);
        instance.setStartCmd(StringUtils.hasText(request.startCmd())
                ? request.startCmd().trim() : app.getStartCmdTemplate());
        instance.setJvmArgs(request.jvmArgs() != null ? request.jvmArgs() : app.getDefaultJvmArgs());
        instance.setProgArgs(request.progArgs() != null ? request.progArgs() : app.getDefaultProgArgs());
        instance.setEnvJson(request.envJson() != null ? request.envJson() : app.getEnvJson());
        instance.setInstallDir(PathUtil.normalizeDir(request.installDir()));
        instance.setSourceType(AppInstance.SourceType.ADOPT);
        instance.setStartTime(LocalDateTime.now().withNano(0));
        instanceMapper.insert(instance);

        releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), app.getId(), instance.getId(), request.versionId(),
                ReleaseRecord.ActionType.ADOPT, true, null);
        return instance.getId();
    }

    // ---------------- 日志 ----------------

    public String log(Long id, int lines) {
        AppInstance instance = getByIdInScopeOrThrow(id);
        Server server = getServer(instance.getServerId());
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            ExecResult result = channel.execute(new RemoteCommand.LogTail(instance.getInstallDir(), lines));
            if (!result.isOk()) {
                throw BizException.paramError("读取日志失败：" + InstanceOperator.shorten(result.stderr()));
            }
            return result.stdout();
        }
    }

    // ---------------- 状态维护（供状态巡检与 Agent 心跳调用） ----------------

    /** 批量更新实例状态，返回是否有变化 */
    public void patchStatus(Long id, AppInstance.InstanceStatus status) {
        AppInstance update = new AppInstance();
        update.setId(id);
        update.setInstStatus(status);
        instanceMapper.updateById(update);
    }

    public void markRunning(Long id, Integer pid) {
        AppInstance update = new AppInstance();
        update.setId(id);
        update.setInstStatus(AppInstance.InstanceStatus.RUNNING);
        update.setPid(pid);
        update.setStartTime(LocalDateTime.now().withNano(0));
        instanceMapper.updateById(update);
    }

    public void markStopped(Long id) {
        // updateById 会跳过 null 字段，清空 pid 必须显式 set，否则页面会看到“已停止但还挂着进程号”
        instanceMapper.update(null, Wrappers.<AppInstance>lambdaUpdate()
                .set(AppInstance::getInstStatus, AppInstance.InstanceStatus.STOPPED)
                .set(AppInstance::getPid, null)
                .eq(AppInstance::getId, id));
    }

    /** 进程消失且不是平台操作导致 → 异常退出，并写一条发布记录（PRD FR-10） */
    public void markAbnormalExit(AppInstance instance, String reason) {
        instanceMapper.update(null, Wrappers.<AppInstance>lambdaUpdate()
                .set(AppInstance::getInstStatus, AppInstance.InstanceStatus.ABNORMAL_EXIT)
                .set(AppInstance::getPid, null)
                .eq(AppInstance::getId, instance.getId()));
        releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                ReleaseRecord.ActionType.STOP, false, reason);
        log.warn("实例异常退出 instanceId={} port={}：{}", instance.getId(), instance.getPort(), reason);
    }

    // ---------------- 内部执行 ----------------

    private boolean doStart(AppInstance instance, boolean writeScripts) {
        Server server = getServer(instance.getServerId());
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            if (writeScripts || instance.getStartCmd() == null) {
                // 启动前确保脚本与配置是最新的：改过参数后不用重新部署
                instance.setJdkPath(jdkResolver.resolve(server, instance.getJdkPath()));
                operator.writeScripts(channel, instance);
                AppInstance update = new AppInstance();
                update.setId(instance.getId());
                update.setJdkPath(instance.getJdkPath());
                instanceMapper.updateById(update);
            }
            Integer pid = operator.start(channel, instance);
            if (!operator.confirmRunning(channel, instance.getInstallDir())) {
                markStopped(instance.getId());
                releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                        ReleaseRecord.ActionType.START, false, "启动后 60 秒内未检测到进程");
                return false;
            }
            markRunning(instance.getId(), pid);
            releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                    ReleaseRecord.ActionType.START, true, null);
            return true;
        } catch (Exception e) {
            log.warn("启动实例失败 instanceId={}：{}", instance.getId(), e.getMessage());
            markStopped(instance.getId());
            releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                    ReleaseRecord.ActionType.START, false, e.getMessage());
            return false;
        }
    }

    private boolean doStop(AppInstance instance) {
        Server server = getServer(instance.getServerId());
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            boolean forced = operator.stop(channel, instance);
            markStopped(instance.getId());
            String reason = forced ? "已强制结束（优雅停机超时）" : null;
            releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                    ReleaseRecord.ActionType.STOP, true, reason);
            return true;
        } catch (Exception e) {
            log.warn("停止实例失败 instanceId={}：{}", instance.getId(), e.getMessage());
            // 停止失败时状态回到未知，避免页面显示“已停止”但进程还在
            patchStatus(instance.getId(), AppInstance.InstanceStatus.UNKNOWN);
            releaseService.record(instance.getDepartmentId(), instance.getEnvironmentId(), instance.getServiceId(), instance.getId(), instance.getVersionId(),
                    ReleaseRecord.ActionType.STOP, false, e.getMessage());
            return false;
        }
    }

    // ---------------- 工具 ----------------

    private Server getServer(Long serverId) {
        Server server = serverMapper.selectById(serverId);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
        }
        return server;
    }

    private List<AppInstanceVO> toVOList(List<AppInstance> instances) {
        if (instances.isEmpty()) {
            return List.of();
        }
        Map<Long, App> apps = new HashMap<>();
        Map<Long, Server> servers = new HashMap<>();
        Map<Long, AppVersion> versions = new HashMap<>();
        appMapper.selectBatchIds(instances.stream().map(AppInstance::getServiceId).distinct().toList())
                .forEach(a -> apps.put(a.getId(), a));
        serverMapper.selectBatchIds(instances.stream().map(AppInstance::getServerId).distinct().toList())
                .forEach(s -> servers.put(s.getId(), s));
        List<Long> versionIds = instances.stream().map(AppInstance::getVersionId).filter(java.util.Objects::nonNull)
                .distinct().toList();
        if (!versionIds.isEmpty()) {
            versionMapper.selectBatchIds(versionIds).forEach(v -> versions.put(v.getId(), v));
        }
        List<AppInstanceVO> result = new ArrayList<>(instances.size());
        for (AppInstance instance : instances) {
            AppInstanceVO vo = new AppInstanceVO();
            vo.setId(instance.getId());
            vo.setServiceId(instance.getServiceId());
            vo.setServerId(instance.getServerId());
            vo.setVersionId(instance.getVersionId());
            vo.setPort(instance.getPort());
            vo.setPid(instance.getPid());
            vo.setInstStatus(instance.getInstStatus() == null ? "UNKNOWN" : instance.getInstStatus().name());
            vo.setJdkPath(instance.getJdkPath());
            vo.setStartCmd(instance.getStartCmd());
            vo.setJvmArgs(instance.getJvmArgs());
            vo.setProgArgs(instance.getProgArgs());
            vo.setEnvJson(instance.getEnvJson());
            vo.setInstallDir(instance.getInstallDir());
            vo.setStartTime(instance.getStartTime());
            vo.setPidMemMb(instance.getPidMemMb());
            vo.setSourceType(instance.getSourceType() == null ? null : instance.getSourceType().name());
            vo.setCreateTime(instance.getCreateTime());
            vo.setUpdateTime(instance.getUpdateTime());
            Optional.ofNullable(apps.get(instance.getServiceId())).ifPresent(app -> {
                vo.setServiceCode(app.getServiceCode());
                vo.setServiceName(app.getServiceName());
            });
            Optional.ofNullable(servers.get(instance.getServerId())).ifPresent(server -> {
                vo.setServerName(server.getServerName());
                vo.setHostIp(server.getHostIp());
            });
            Optional.ofNullable(versions.get(instance.getVersionId()))
                    .ifPresent(version -> vo.setVersionNo(version.getBuildNo() == null
                            ? version.getVersionNo()
                            : version.getVersionNo() + "#" + version.getBuildNo()));
            result.add(vo);
        }
        return result;
    }

    /** 供部署流程判断服务器是否可用 */
    public boolean isServerOnline(Server server) {
        return server.getOnlineStatus() == OnlineStatus.ONLINE;
    }

    /** 批量操作结果 */
    public record BatchResult(int accepted, List<String> rejected) {
    }
}
