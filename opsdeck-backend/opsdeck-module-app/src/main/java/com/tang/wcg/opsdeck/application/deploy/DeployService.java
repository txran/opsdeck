package com.tang.wcg.opsdeck.application.deploy;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.application.AppErrorCode;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.app.AppService;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.InstanceLayout;
import com.tang.wcg.opsdeck.application.instance.JdkResolver;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.application.version.VersionStorage;
import com.tang.wcg.opsdeck.common.config.ExecutorConfig;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.server.manage.ServerPortPool;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 部署与回滚（PRD FR-09、FR-13、FR-14，技术设计 7.4）。
 * <p>
 * 创建任务时只做本地校验与落库，真正的远程执行交给 {@link DeployWorker} 在线程池里跑，
 * 前端每 2 秒轮询任务详情看进度。
 */
@Slf4j
@Service
public class DeployService {

    private static final DateTimeFormatter TASK_NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final DeployTaskMapper taskMapper;
    private final DeployItemMapper itemMapper;
    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final AppInstanceMapper instanceMapper;
    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final JdkResolver jdkResolver;
    private final DeployLockService lockService;
    private final DeployWorker worker;
    private final VersionStorage versionStorage;
    private final DataScopeService dataScopeService;
    private final ThreadPoolTaskExecutor executor;

    public DeployService(DeployTaskMapper taskMapper,
                         DeployItemMapper itemMapper,
                         AppMapper appMapper,
                         AppVersionMapper versionMapper,
                         AppInstanceMapper instanceMapper,
                         ServerMapper serverMapper,
                         RemoteChannelFactory channelFactory,
                         JdkResolver jdkResolver,
                         DeployLockService lockService,
                         DeployWorker worker,
                         VersionStorage versionStorage,
                         DataScopeService dataScopeService,
                         @Qualifier(ExecutorConfig.DEPLOY_TASK_EXECUTOR) ThreadPoolTaskExecutor executor) {
        this.taskMapper = taskMapper;
        this.itemMapper = itemMapper;
        this.appMapper = appMapper;
        this.versionMapper = versionMapper;
        this.instanceMapper = instanceMapper;
        this.serverMapper = serverMapper;
        this.channelFactory = channelFactory;
        this.jdkResolver = jdkResolver;
        this.lockService = lockService;
        this.worker = worker;
        this.versionStorage = versionStorage;
        this.dataScopeService = dataScopeService;
        this.executor = executor;
    }

    // ---------------- 预检 ----------------

    /**
     * 部署预检（技术设计 7.4）：服务器在线、安装目录已配置、JDK 可用、端口空闲、磁盘够用。
     * 预检只读，不写任何任务；某一项失败不影响其他项的检查结果。
     */
    public DeployPrecheckResult precheck(DeployPrecheckRequest request) {
        App app = getService(request.serviceId());
        AppVersion version = getVersion(app.getId(), request.versionId());
        DataScope scope = dataScopeService.current();
        Set<String> seen = new LinkedHashSet<>();
        List<DeployPrecheckResult.ItemResult> results = new ArrayList<>();
        long jarMb = version.getFileSize() == null ? 0 : version.getFileSize() / 1024 / 1024 + 1;
        // 版本文件与目标无关，只查一次；REPO 模式下每次 exists 都是一次 SSH + md5sum
        boolean versionFileExists = versionStorage.exists(version);

        for (DeployItemRequest item : request.items()) {
            List<String> errors = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            AppInstance instance = null;
            Server server = null;
            Integer port = item.port();

            if (item.instanceId() != null) {
                instance = instanceMapper.selectById(item.instanceId());
                if (instance == null || !app.getId().equals(instance.getServiceId())) {
                    results.add(new DeployPrecheckResult.ItemResult(String.valueOf(item.serverId()), null, port,
                            false, List.of("实例不存在或不属于该服务"), List.of()));
                    continue;
                }
                if (!scope.allows(instance.getDepartmentId(), instance.getEnvironmentId())) {
                    errors.add("实例不在当前部门/环境");
                }
                port = instance.getPort();
                server = serverMapper.selectById(instance.getServerId());
            } else if (item.serverId() != null) {
                server = serverMapper.selectById(item.serverId());
            }
            if (server == null) {
                results.add(new DeployPrecheckResult.ItemResult(String.valueOf(item.serverId()), null, port,
                        false, List.of("服务器不存在"), List.of()));
                continue;
            }
            if (port == null) {
                results.add(new DeployPrecheckResult.ItemResult(server.getId().toString(), server.getServerName(),
                        null, false, List.of("端口不能为空"), List.of()));
                continue;
            }
            if (!scope.allows(server.getDepartmentId(), server.getEnvironmentId())) {
                errors.add("服务器不在当前部门/环境");
            }
            if (!java.util.Objects.equals(app.getDepartmentId(), server.getDepartmentId())
                    || !java.util.Objects.equals(app.getEnvironmentId(), server.getEnvironmentId())) {
                errors.add("服务与服务器不在同一部门+环境");
            }
            if (!seen.add(server.getId() + ":" + port)) {
                errors.add("同一台服务器上端口 " + port + " 重复");
            }

            if (!server.isApp()) {
                errors.add("该服务器是制品库类型，不能部署服务");
            }
            if (instance == null && server.isApp()) {
                String poolError = newInstancePortPoolError(server, port);
                if (poolError != null) {
                    errors.add(poolError);
                }
            }
            if (server.getOnlineStatus() != OnlineStatus.ONLINE) {
                errors.add("服务器未在线（当前状态：" + server.getOnlineStatus().getLabel() + "）");
            }
            if (!server.hasInstallRoot()) {
                errors.add("请先为该服务器配置实例安装目录");
            }
            if (!versionFileExists) {
                errors.add("版本文件不存在，请重新上传版本");
            }
            try {
                jdkResolver.resolve(server, item.jdkPath() != null ? item.jdkPath()
                        : instance == null ? null : instance.getJdkPath());
            } catch (BizException e) {
                errors.add(e.getMessage());
            }
            AppService.checkOne(item.startCmd());
            AppService.checkOne(item.jvmArgs());
            AppService.checkOne(item.progArgs());

            // 端口与磁盘要连服务器查；本地已经有错误时不连，省一次超时等待
            if (errors.isEmpty() && server.hasInstallRoot()) {
                String installDir = instance != null ? instance.getInstallDir()
                        : InstanceLayout.installDir(server, app, port);
                try (RemoteChannel channel = channelFactory.open(server)) {
                    channel.connect();
                    boolean occupiesItself = instance != null
                            && instance.getInstStatus() == AppInstance.InstanceStatus.RUNNING;
                    if (!occupiesItself) {
                        ExecResult portCheck = channel.execute(new RemoteCommand.PortCheck(port));
                        if (portCheck.isOk() && "OCCUPIED".equalsIgnoreCase(portCheck.stdout().trim())) {
                            errors.add(AppErrorCode.PORT_OCCUPIED.format(port));
                        }
                    }
                    ExecResult free = channel.execute(new RemoteCommand.DiskFreeMb(server.getInstallRoot()));
                    if (free.isOk()) {
                        try {
                            long freeMb = Long.parseLong(free.stdout().trim());
                            if (freeMb < jarMb + 200) {
                                errors.add(AppErrorCode.DISK_SPACE_INSUFFICIENT.format(server.getServerName())
                                        + "：剩余 " + freeMb + "MB，需要 " + (jarMb + 200) + "MB");
                            }
                        } catch (NumberFormatException ignored) {
                            warnings.add("无法读取磁盘剩余空间，跳过磁盘检查");
                        }
                    } else {
                        warnings.add("无法读取磁盘剩余空间，跳过磁盘检查");
                    }
                    if (instance != null && instance.getInstStatus() == AppInstance.InstanceStatus.RUNNING) {
                        warnings.add("该实例正在运行，部署时会先停止再启动");
                    }
                } catch (BizException e) {
                    errors.add(e.getMessage());
                }
            }

            results.add(new DeployPrecheckResult.ItemResult(server.getId().toString(), server.getServerName(),
                    port, errors.isEmpty(), errors, warnings));
        }

        boolean passed = results.stream().allMatch(DeployPrecheckResult.ItemResult::ok);
        return new DeployPrecheckResult(passed, version.getFileSize() == null ? 0 : version.getFileSize(), results);
    }

    /**
     * 按服务器端口池为新实例分配端口：每台服务器独立取池内最小未占用端口。
     * 已删除实例不占用端口；已有实例重新部署不经过这里，沿用原端口。
     */
    public PortAllocationResult allocatePorts(PortAllocationRequest request) {
        DataScope scope = dataScopeService.current();
        List<Long> serverIds = request.serverIds() == null ? List.of() : request.serverIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (serverIds.isEmpty()) {
            return new PortAllocationResult(List.of());
        }

        Map<Long, Set<Integer>> occupied = new HashMap<>();
        List<AppInstance> instances = instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getServerId, serverIds));
        if (instances != null) {
            for (AppInstance instance : instances) {
                if (instance.getServerId() != null && instance.getPort() != null) {
                    occupied.computeIfAbsent(instance.getServerId(), k -> new HashSet<>()).add(instance.getPort());
                }
            }
        }

        List<PortAllocationItem> items = new ArrayList<>();
        for (Long serverId : serverIds) {
            Server server = serverMapper.selectById(serverId);
            if (server == null) {
                items.add(new PortAllocationItem(serverId, null, null, "服务器不存在"));
                continue;
            }
            if (!scope.allows(server.getDepartmentId(), server.getEnvironmentId())) {
                items.add(new PortAllocationItem(serverId, server.getServerName(), null, "服务器不在当前部门/环境"));
                continue;
            }
            if (!server.isApp()) {
                items.add(new PortAllocationItem(serverId, server.getServerName(), null, "该服务器是制品库，不能分配服务端口"));
                continue;
            }
            if (!validPool(server)) {
                items.add(new PortAllocationItem(serverId, server.getServerName(), null, "请先为该服务器配置服务端口池"));
                continue;
            }
            Set<Integer> used = occupied.getOrDefault(serverId, Set.of());
            Integer allocated = null;
            for (int port = server.getServicePortStart(); port <= server.getServicePortEnd(); port++) {
                if (!used.contains(port)) {
                    allocated = port;
                    break;
                }
            }
            if (allocated == null) {
                items.add(new PortAllocationItem(serverId, server.getServerName(), null,
                        "端口池已耗尽（" + server.getServicePortStart() + "-" + server.getServicePortEnd() + "）"));
            } else {
                items.add(new PortAllocationItem(serverId, server.getServerName(), allocated, null));
            }
        }
        return new PortAllocationResult(items);
    }

    private static boolean validPool(Server server) {
        Integer start = server.getServicePortStart();
        Integer end = server.getServicePortEnd();
        return start != null && end != null && start >= ServerPortPool.MIN_PORT
                && end <= ServerPortPool.MAX_PORT && start <= end;
    }

    private static String newInstancePortPoolError(Server server, Integer port) {
        if (!validPool(server)) {
            return "请先为该服务器配置服务端口池";
        }
        if (!ServerPortPool.contains(server.getServicePortStart(), server.getServicePortEnd(), port)) {
            return "端口 " + port + " 不在服务端口池 " + server.getServicePortStart()
                    + "-" + server.getServicePortEnd() + " 内";
        }
        return null;
    }

    // ---------------- 创建任务 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Long create(DeployCreateRequest request) {
        App app = getService(request.serviceId());
        AppVersion version = getVersion(app.getId(), request.versionId());
        requireEnabled(version);
        if (!versionStorage.exists(version)) {
            throw BizException.paramError("版本文件不存在，请重新上传版本");
        }

        List<Target> targets = resolveTargets(app, request.items());
        List<Target> locked = acquireLocks(targets, app.getId(), version.getId());
        try {
            DeployTask task = newTask(app, version, DeployTask.TaskType.DEPLOY, targets.size());
            taskMapper.insert(task);
            for (Target target : targets) {
                AppInstance instance = upsertInstance(task, app, version, target);
                insertItem(task, target, instance);
            }
            submitAfterCommit(task.getId());
            return task.getId();
        } catch (RuntimeException e) {
            locked.forEach(t -> lockService.release(app.getId(), version.getId(), t.serverId, t.port));
            throw e;
        }
    }

    /** 回滚到指定版本：与部署同一条执行链，失败会恢复原版本 */
    @Transactional(rollbackFor = Exception.class)
    public Long rollback(Long instanceId, Long versionId) {
        AppInstance instance = instanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new BizException(AppErrorCode.INSTANCE_NOT_FOUND);
        }
        dataScopeService.requireInScope(instance.getDepartmentId(), instance.getEnvironmentId());
        App app = getService(instance.getServiceId());
        AppVersion version = getVersion(app.getId(), versionId);
        requireEnabled(version);
        if (!versionStorage.exists(version)) {
            throw BizException.paramError("版本文件不存在，请重新上传版本");
        }
        if (version.getId().equals(instance.getVersionId())) {
            throw BizException.paramError("目标版本与当前版本相同，无需回滚");
        }
        Server server = serverMapper.selectById(instance.getServerId());
        if (server == null) {
            throw new BizException(com.tang.wcg.opsdeck.server.manage.ServerErrorCode.SERVER_NOT_FOUND);
        }
        checkDeployable(server, app, instance.getPort());

        Target target = new Target(server, instance, instance.getPort(), instance.getJdkPath(),
                instance.getStartCmd(), instance.getJvmArgs(), instance.getProgArgs(), instance.getEnvJson());
        List<Target> targets = List.of(target);
        List<Target> locked = acquireLocks(targets, app.getId(), version.getId());
        try {
            DeployTask task = newTask(app, version, DeployTask.TaskType.ROLLBACK, 1);
            taskMapper.insert(task);
            insertItem(task, target, instance);
            submitAfterCommit(task.getId());
            return task.getId();
        } catch (RuntimeException e) {
            locked.forEach(t -> lockService.release(app.getId(), version.getId(), t.serverId, t.port));
            throw e;
        }
    }

    /** 重试失败的任务项：沿用同一个任务，只把失败项重置为待执行 */
    public Long retry(Long taskId) {
        DeployTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw BizException.paramError("任务不存在");
        }
        dataScopeService.requireInScope(task.getDepartmentId(), task.getEnvironmentId());
        if (task.getTaskStatus() == DeployTask.TaskStatus.RUNNING) {
            throw BizException.paramError("任务正在执行中，请稍候");
        }
        List<DeployItem> failed = itemMapper.selectList(Wrappers.<DeployItem>lambdaQuery()
                .eq(DeployItem::getTaskId, taskId)
                .eq(DeployItem::getItemStatus, DeployItem.ItemStatus.FAIL));
        if (failed.isEmpty()) {
            throw BizException.paramError("没有失败的任务项需要重试");
        }
        List<Target> locked = new ArrayList<>();
        for (DeployItem item : failed) {
            if (!lockService.acquire(task.getServiceId(), task.getVersionId(), item.getServerId(), item.getPort())) {
                locked.forEach(t -> lockService.release(task.getServiceId(), task.getVersionId(),
                        t.serverId, t.port));
                throw new BizException(AppErrorCode.DEPLOY_IN_PROGRESS);
            }
            locked.add(new Target(item.getServerId(), item.getPort()));
        }
        try {
            for (DeployItem item : failed) {
                DeployItem patch = new DeployItem();
                patch.setId(item.getId());
                patch.setItemStatus(DeployItem.ItemStatus.PENDING);
                patch.setErrorMsg("");
                itemMapper.updateById(patch);
            }
            DeployTask patch = new DeployTask();
            patch.setId(taskId);
            patch.setTaskStatus(DeployTask.TaskStatus.RUNNING);
            patch.setSuccessCount(0);
            patch.setFailCount(0);
            patch.setEndTime(null);
            taskMapper.updateById(patch);
        } catch (RuntimeException e) {
            locked.forEach(t -> lockService.release(task.getServiceId(), task.getVersionId(),
                    t.serverId, t.port));
            throw e;
        }
        submitAfterCommit(taskId);
        return taskId;
    }

    // ---------------- 查询 ----------------

    public PageResult<DeployTaskVO> page(DeployQuery query) {
        DataScope scope = dataScopeService.current();
        var wrapper = Wrappers.<DeployTask>lambdaQuery()
                .in(DeployTask::getDepartmentId, scope.departmentIds())
                .eq(DeployTask::getEnvironmentId, scope.environmentId())
                .eq(query.getServiceId() != null, DeployTask::getServiceId, query.getServiceId())
                .eq(query.getStatus() != null, DeployTask::getTaskStatus, query.getStatus())
                .orderByDesc(DeployTask::getId);
        Page<DeployTask> page = taskMapper.selectPage(Page.of(query.safePageNum(), query.safePageSize()), wrapper);
        List<DeployTaskVO> list = page.getRecords().stream().map(task -> toVO(task, null)).toList();
        return PageResult.of(page, list);
    }

    public DeployTaskVO detail(Long taskId) {
        DeployTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw BizException.paramError("任务不存在");
        }
        dataScopeService.requireInScope(task.getDepartmentId(), task.getEnvironmentId());
        List<DeployItem> items = itemMapper.selectList(Wrappers.<DeployItem>lambdaQuery()
                .eq(DeployItem::getTaskId, taskId)
                .orderByAsc(DeployItem::getId));
        return toVO(task, items);
    }

    // ---------------- 内部 ----------------

    private DeployTask newTask(App app, AppVersion version, DeployTask.TaskType type, int total) {
        DeployTask task = new DeployTask();
        task.setDepartmentId(app.getDepartmentId());
        task.setEnvironmentId(app.getEnvironmentId());
        task.setTaskNo("D" + LocalDateTime.now().format(TASK_NO_FORMAT)
                + String.format("%03d", ThreadLocalRandom.current().nextInt(1000)));
        task.setServiceId(app.getId());
        task.setVersionId(version.getId());
        task.setTaskType(type);
        task.setTaskStatus(DeployTask.TaskStatus.RUNNING);
        task.setTotalCount(total);
        task.setSuccessCount(0);
        task.setFailCount(0);
        task.setStartTime(LocalDateTime.now().withNano(0));
        return task;
    }

    /**
     * 解析部署目标：已有实例沿用它的服务器与端口，新实例按服务器配置拼出安装目录。
     * 同时校验端口是否已被别的实例占用（uk_server_port 是数据库层的最后一道保障）。
     */
    private List<Target> resolveTargets(App app, List<DeployItemRequest> items) {
        List<Target> targets = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (DeployItemRequest item : items) {
            AppService.checkOne(item.startCmd());
            AppService.checkOne(item.jvmArgs());
            AppService.checkOne(item.progArgs());

            if (item.instanceId() != null) {
                AppInstance instance = instanceMapper.selectById(item.instanceId());
                if (instance == null || !app.getId().equals(instance.getServiceId())) {
                    throw BizException.paramError("实例不存在或不属于该服务");
                }
                dataScopeService.requireInScope(instance.getDepartmentId(), instance.getEnvironmentId());
                Server server = serverMapper.selectById(instance.getServerId());
                if (server == null) {
                    throw new BizException(com.tang.wcg.opsdeck.server.manage.ServerErrorCode.SERVER_NOT_FOUND);
                }
                checkDeployable(server, app, instance.getPort());
                if (!seen.add(server.getId() + ":" + instance.getPort())) {
                    throw BizException.paramError("同一台服务器上端口 " + instance.getPort() + " 重复");
                }
                targets.add(new Target(server, instance, instance.getPort(),
                        pick(item.jdkPath(), instance.getJdkPath()),
                        pick(item.startCmd(), instance.getStartCmd()),
                        pick(item.jvmArgs(), instance.getJvmArgs()),
                        pick(item.progArgs(), instance.getProgArgs()),
                        pick(item.envJson(), instance.getEnvJson())));
                continue;
            }

            if (item.serverId() == null || item.port() == null) {
                throw BizException.paramError("新部署需要指定服务器与端口");
            }
            Server server = serverMapper.selectById(item.serverId());
            if (server == null) {
                throw new BizException(com.tang.wcg.opsdeck.server.manage.ServerErrorCode.SERVER_NOT_FOUND);
            }
            checkDeployable(server, app, item.port());
            String poolError = newInstancePortPoolError(server, item.port());
            if (poolError != null) {
                throw BizException.paramError(poolError);
            }
            Long occupied = instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                    .eq(AppInstance::getServerId, server.getId())
                    .eq(AppInstance::getPort, item.port()));
            if (occupied != null && occupied > 0) {
                throw BizException.paramError("该服务器上端口 " + item.port() + " 已有实例，请直接选择该实例重新部署");
            }
            if (!seen.add(server.getId() + ":" + item.port())) {
                throw BizException.paramError("同一台服务器上端口 " + item.port() + " 重复");
            }
            targets.add(new Target(server, null, item.port(),
                    item.jdkPath(),
                    pick(item.startCmd(), app.getStartCmdTemplate()),
                    pick(item.jvmArgs(), app.getDefaultJvmArgs()),
                    pick(item.progArgs(), app.getDefaultProgArgs()),
                    pick(item.envJson(), app.getEnvJson())));
        }
        return targets;
    }

    private void checkDeployable(Server server, App app, int port) {
        DataScope scope = dataScopeService.current();
        if (!scope.allows(server.getDepartmentId(), server.getEnvironmentId())) {
            throw new BizException(com.tang.wcg.opsdeck.system.SystemErrorCode.CONTEXT_FORBIDDEN,
                    "服务器不在当前部门/环境");
        }
        if (!java.util.Objects.equals(app.getDepartmentId(), server.getDepartmentId())
                || !java.util.Objects.equals(app.getEnvironmentId(), server.getEnvironmentId())) {
            throw new BizException(com.tang.wcg.opsdeck.system.SystemErrorCode.CONTEXT_FORBIDDEN,
                    "服务与服务器不在同一部门+环境");
        }
        if (!server.isApp()) {
            throw BizException.paramError("该服务器是制品库类型，不能部署服务");
        }
        if (server.getOnlineStatus() != OnlineStatus.ONLINE) {
            throw new BizException(AppErrorCode.SERVER_STATUS_UNCONFIRMED);
        }
        if (!server.hasInstallRoot()) {
            throw new BizException(com.tang.wcg.opsdeck.server.manage.ServerErrorCode.INSTALL_ROOT_MISSING,
                    com.tang.wcg.opsdeck.server.manage.ServerErrorCode.INSTALL_ROOT_MISSING.format(server.getServerName()));
        }
        // 安装目录合法性在这里再校验一次：目录名由服务编码与端口拼成
        InstanceLayout.installDir(server, app, port);
    }

    /** 按实例新建或更新，返回实例实体 */
    private AppInstance upsertInstance(DeployTask task, App app, AppVersion version, Target target) {
        if (target.instance != null) {
            AppInstance update = new AppInstance();
            update.setId(target.instance.getId());
            // version_id 不在这里改：部署失败并恢复旧实例时，库里必须仍指向实际运行的那一份；
            // 新版本由 DeployWorker 在确认进程存活后写回。
            update.setInstStatus(AppInstance.InstanceStatus.DEPLOYING);
            update.setJdkPath(target.jdkPath);
            update.setStartCmd(target.startCmd);
            update.setJvmArgs(target.jvmArgs);
            update.setProgArgs(target.progArgs);
            update.setEnvJson(target.envJson);
            instanceMapper.updateById(update);
            return target.instance;
        }
        AppInstance instance = new AppInstance();
        instance.setDepartmentId(target.server.getDepartmentId());
        instance.setEnvironmentId(target.server.getEnvironmentId());
        instance.setServiceId(app.getId());
        instance.setServerId(target.server.getId());
        instance.setVersionId(version.getId());
        instance.setPort(target.port);
        instance.setInstStatus(AppInstance.InstanceStatus.DEPLOYING);
        instance.setJdkPath(jdkResolver.resolve(target.server, target.jdkPath));
        instance.setStartCmd(target.startCmd);
        instance.setJvmArgs(target.jvmArgs);
        instance.setProgArgs(target.progArgs);
        instance.setEnvJson(target.envJson);
        instance.setInstallDir(InstanceLayout.installDir(target.server, app, target.port));
        instance.setSourceType(AppInstance.SourceType.DEPLOY);
        instanceMapper.insert(instance);
        return instance;
    }

    private void insertItem(DeployTask task, Target target, AppInstance instance) {
        DeployItem item = new DeployItem();
        item.setTaskId(task.getId());
        item.setServerId(target.server.getId());
        item.setInstanceId(instance.getId());
        item.setPort(target.port);
        item.setItemStatus(DeployItem.ItemStatus.PENDING);
        itemMapper.insert(item);
    }

    private List<Target> acquireLocks(List<Target> targets, Long serviceId, Long versionId) {
        List<Target> locked = new ArrayList<>();
        for (Target target : targets) {
            if (!lockService.acquire(serviceId, versionId, target.serverId, target.port)) {
                locked.forEach(t -> lockService.release(serviceId, versionId, t.serverId, t.port));
                throw new BizException(AppErrorCode.DEPLOY_IN_PROGRESS);
            }
            locked.add(target);
        }
        return locked;
    }

    /** 事务提交后再交给线程池，否则 worker 可能读不到刚写入的任务与任务项 */
    private void submitAfterCommit(Long taskId) {
        Runnable submit = () -> {
            try {
                executor.execute(() -> worker.run(taskId));
            } catch (Exception e) {
                log.error("提交部署任务失败 taskId={}", taskId, e);
                DeployTask patch = new DeployTask();
                patch.setId(taskId);
                patch.setTaskStatus(DeployTask.TaskStatus.INTERRUPTED);
                patch.setEndTime(LocalDateTime.now().withNano(0));
                taskMapper.updateById(patch);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit.run();
                }
            });
        } else {
            submit.run();
        }
    }

    private App getService(Long serviceId) {
        App app = appMapper.selectById(serviceId);
        if (app == null) {
            throw new BizException(AppErrorCode.APP_NOT_FOUND);
        }
        dataScopeService.requireInScope(app.getDepartmentId(), app.getEnvironmentId());
        return app;
    }

    private AppVersion getVersion(Long serviceId, Long versionId) {
        AppVersion version = versionMapper.selectById(versionId);
        if (version == null || !serviceId.equals(version.getServiceId())) {
            throw BizException.paramError("版本不存在或不属于该服务");
        }
        dataScopeService.requireInScope(version.getDepartmentId(), version.getEnvironmentId());
        return version;
    }

    private static void requireEnabled(AppVersion version) {
        if (!Boolean.TRUE.equals(version.getEnabled())) {
            throw new BizException(AppErrorCode.VERSION_DISABLED);
        }
    }

    private static String pick(String preferred, String fallback) {
        return StringUtils.hasText(preferred) ? preferred.trim() : fallback;
    }

    private DeployTaskVO toVO(DeployTask task, List<DeployItem> items) {
        DeployTaskVO vo = new DeployTaskVO();
        vo.setId(task.getId());
        vo.setTaskNo(task.getTaskNo());
        vo.setServiceId(task.getServiceId());
        vo.setVersionId(task.getVersionId());
        vo.setTaskType(task.getTaskType() == null ? null : task.getTaskType().name());
        vo.setTaskStatus(task.getTaskStatus() == null ? null : task.getTaskStatus().name());
        vo.setTotalCount(task.getTotalCount());
        vo.setSuccessCount(task.getSuccessCount());
        vo.setFailCount(task.getFailCount());
        vo.setStartTime(task.getStartTime());
        vo.setEndTime(task.getEndTime());
        vo.setCreateTime(task.getCreateTime());

        App app = appMapper.selectById(task.getServiceId());
        if (app != null) {
            vo.setServiceCode(app.getServiceCode());
            vo.setServiceName(app.getServiceName());
        }
        AppVersion version = versionMapper.selectById(task.getVersionId());
        if (version != null) {
            vo.setVersionNo(version.getBuildNo() == null
                    ? version.getVersionNo()
                    : version.getVersionNo() + "#" + version.getBuildNo());
        }
        if (items != null) {
            Map<Long, Server> servers = new HashMap<>();
            List<Long> serverIds = items.stream().map(DeployItem::getServerId).distinct().toList();
            if (!serverIds.isEmpty()) {
                serverMapper.selectBatchIds(serverIds).forEach(s -> servers.put(s.getId(), s));
            }
            List<DeployTaskVO.Item> vos = new ArrayList<>(items.size());
            for (DeployItem item : items) {
                DeployTaskVO.Item iv = new DeployTaskVO.Item();
                iv.setId(item.getId());
                iv.setInstanceId(item.getInstanceId());
                iv.setServerId(item.getServerId());
                iv.setPort(item.getPort());
                iv.setItemStatus(item.getItemStatus() == null ? null : item.getItemStatus().name());
                iv.setCurrentStep(item.getCurrentStep());
                iv.setStepLog(item.getStepLog());
                iv.setErrorMsg(item.getErrorMsg());
                iv.setStartTime(item.getStartTime());
                iv.setEndTime(item.getEndTime());
                Server server = servers.get(item.getServerId());
                if (server != null) {
                    iv.setServerName(server.getServerName());
                    iv.setHostIp(server.getHostIp());
                }
                vos.add(iv);
            }
            vo.setItems(vos);
        }
        return vo;
    }

    /** 解析后的部署目标 */
    private static final class Target {
        private final Server server;
        private final AppInstance instance;
        private final Long serverId;
        private final Integer port;
        private final String jdkPath;
        private final String startCmd;
        private final String jvmArgs;
        private final String progArgs;
        private final String envJson;

        private Target(Server server, AppInstance instance, Integer port, String jdkPath,
                       String startCmd, String jvmArgs, String progArgs, String envJson) {
            this.server = server;
            this.instance = instance;
            this.serverId = server.getId();
            this.port = port;
            this.jdkPath = jdkPath;
            this.startCmd = startCmd;
            this.jvmArgs = jvmArgs;
            this.progArgs = progArgs;
            this.envJson = envJson;
        }

        /** 仅用于重试时占锁 */
        private Target(Long serverId, Integer port) {
            this.server = null;
            this.instance = null;
            this.serverId = serverId;
            this.port = port;
            this.jdkPath = null;
            this.startCmd = null;
            this.jvmArgs = null;
            this.progArgs = null;
            this.envJson = null;
        }
    }
}
