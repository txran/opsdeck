package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.server.channel.ExecResult;
import com.tang.wcg.opsdeck.server.channel.HostMeta;
import com.tang.wcg.opsdeck.server.channel.RemoteChannel;
import com.tang.wcg.opsdeck.server.channel.RemoteChannelFactory;
import com.tang.wcg.opsdeck.server.channel.RemoteCommand;
import com.tang.wcg.opsdeck.server.channel.SshConnectInfo;
import com.tang.wcg.opsdeck.server.metric.MetricLatest;
import com.tang.wcg.opsdeck.server.metric.MetricService;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 服务器管理（PRD FR-01、FR-03，ADR-014、ADR-015）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerService {

    /** 默认实例安装目录：服务器登录用户主目录下的 .opsdeck */
    public static final String DEFAULT_INSTALL_DIR = ".opsdeck";

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final List<ServerDeleteChecker> deleteCheckers;
    private final ObjectProvider<ServerInstanceStatsProvider> statsProvider;
    private final MetricService metricService;
    private final DataScopeService dataScopeService;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    /**
     * 新增（SSH 模式）。APP 校验实例安装目录可写；REPO 校验存放根目录可写且全局唯一。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(ServerCreateRequest request) {
        ServerType type = request.getServerType() == null ? ServerType.APP : request.getServerType();
        DataScope scope = dataScopeService.current();
        checkNameUnique(request.getServerName(), null, scope);
        SshConnectInfo info = request.toSshInfo();

        Server server = new Server();
        server.setDepartmentId(scope.departmentId());
        server.setEnvironmentId(scope.environmentId());
        server.setServerName(request.getServerName());
        server.setHostIp(request.getHostIp());
        server.setServerType(type);
        server.setAccessType(request.getAccessType());
        server.setAccessPort(request.getAccessPort());
        server.setSshUser(request.getSshUser());
        server.setAuthSecret(request.encryptedSecret());
        server.setKeyPassphrase(request.encryptedPassphrase());
        server.setOnlineStatus(OnlineStatus.OFFLINE);
        server.setFailCount(0);

        if (type == ServerType.REPO) {
            checkRepoSshOnly(request.getAccessType());
            checkRepoUnique(null, scope);
            checkRootFormat(request.getRepoRoot(), "制品库存放根目录");
            checkPathWritable(info, PathUtil.normalizeDir(request.getRepoRoot()), request.getServerName(), false);
            server.setRepoRoot(PathUtil.normalizeDir(request.getRepoRoot()));
        } else {
            ServerPortPool.validate(request.getServicePortStart(), request.getServicePortEnd());
            String installRoot = StringUtils.hasText(request.getInstallRoot())
                    ? request.getInstallRoot()
                    : resolveDefaultInstallRoot(info);
            checkRootFormat(installRoot, "实例安装目录");
            checkPathWritable(info, PathUtil.normalizeDir(installRoot), request.getServerName(), true);
            server.setInstallRoot(PathUtil.normalizeDir(installRoot));
            server.setServicePortStart(request.getServicePortStart());
            server.setServicePortEnd(request.getServicePortEnd());
        }
        HostMeta meta = readHostMeta(info);
        if (meta != null) {
            server.setOsName(meta.osName());
            server.setCpuArch(meta.cpuArch());
            server.setCpuCores(meta.cpuCores());
        }
        serverMapper.insert(server);

        // 事务提交后自动触发一次 JDK 扫描；REPO 不扫描（PRD FR-01、FR-02）
        if (type == ServerType.APP) {
            eventPublisher.publishEvent(new ServerRegisteredEvent(server.getId()));
        }
        return server.getId();
    }

    /** 编辑。密码或私钥留空表示不修改；类型切换时按 ck_repo_no_jdk 清空角色专属字段。 */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, ServerUpdateRequest request) {
        Server server = getByIdInScopeOrThrow(id);
        DataScope scope = dataScopeService.current();
        ServerType newType = request.getServerType() == null ? server.getServerType() : request.getServerType();
        ServerType oldType = server.getServerType();
        checkNameUnique(request.getServerName(), id, scope);

        boolean ssh = server.getAccessType() != null && server.getAccessType().isSsh();
        boolean remoteCheck = request.hasNewSecret()
                || !request.getHostIp().equals(server.getHostIp())
                || !request.getAccessPort().equals(server.getAccessPort());

        if (ssh) {
            if (!StringUtils.hasText(request.getSshUser())) {
                throw BizException.paramError("SSH 用户名不能为空");
            }
            remoteCheck = remoteCheck || !request.getSshUser().equals(server.getSshUser());
        }

        if (newType == ServerType.REPO) {
            checkRepoSshOnly(server.getAccessType());
            checkRepoUnique(id, scope);
            checkRootFormat(request.getRepoRoot(), "制品库存放根目录");
            boolean repoChanged = !PathUtil.normalizeDir(request.getRepoRoot()).equals(server.getRepoRoot());
            if (ssh && (remoteCheck || repoChanged)) {
                checkPathWritable(mergeSshInfo(server, request), PathUtil.normalizeDir(request.getRepoRoot()),
                        request.getServerName(), false);
            }
            server.setRepoRoot(PathUtil.normalizeDir(request.getRepoRoot()));
            // APP -> REPO：同一条更新里清空 JDK 四列、默认主版本、安装目录与端口池（ck_repo_no_jdk）
            server.setJdk8Home(null);
            server.setJdk11Home(null);
            server.setJdk17Home(null);
            server.setJdk21Home(null);
            server.setDefaultJdkMajor(null);
            server.setInstallRoot(null);
            server.setServicePortStart(null);
            server.setServicePortEnd(null);
        } else {
            ServerPortPool.validate(request.getServicePortStart(), request.getServicePortEnd());
            String installRoot;
            if (StringUtils.hasText(request.getInstallRoot())) {
                installRoot = request.getInstallRoot();
            } else if (server.hasInstallRoot()) {
                installRoot = server.getInstallRoot();
            } else {
                installRoot = resolveDefaultInstallRoot(server);
            }
            checkRootFormat(installRoot, "实例安装目录");
            boolean installChanged = !PathUtil.normalizeDir(installRoot).equals(server.getInstallRoot());
            if (ssh && (remoteCheck || installChanged)) {
                checkPathWritable(mergeSshInfo(server, request), PathUtil.normalizeDir(installRoot),
                        request.getServerName(), true);
            }
            server.setInstallRoot(PathUtil.normalizeDir(installRoot));
            server.setServicePortStart(request.getServicePortStart());
            server.setServicePortEnd(request.getServicePortEnd());
            // REPO -> APP 保留 repoRoot，便于再切回
        }

        server.setServerName(request.getServerName());
        server.setHostIp(request.getHostIp());
        server.setAccessPort(request.getAccessPort());
        server.setServerType(newType);
        if (ssh) {
            server.setSshUser(request.getSshUser());
            if (request.hasNewSecret()) {
                server.setAuthSecret(CryptoUtil.encrypt(request.plainAuthSecret()));
            }
            if (request.hasNewPassphrase()) {
                server.setKeyPassphrase(CryptoUtil.encrypt(request.plainKeyPassphrase()));
            }
        }
        // ck_repo_no_jdk 要求 REPO 行不能带 JDK/安装目录。updateById 跳过 null，
        // 必须在改 server_type 之前先显式清空，否则约束会在 updateById 这一步拦截。
        if (oldType == ServerType.APP && newType == ServerType.REPO) {
            ServerInstanceStatsProvider stats = statsProvider == null ? null : statsProvider.getIfAvailable();
            if (stats != null) {
                ServerInstanceStatsProvider.ServerInstanceStats counts = stats.stats(id);
                if (counts != null && counts.total() > 0) {
                    throw new BizException(ServerErrorCode.SERVER_IN_USE,
                            "该服务器上仍有 " + counts.total() + " 个实例，请先迁移或删除实例后再切换为制品库");
                }
            }
            serverMapper.update(null, Wrappers.<Server>lambdaUpdate()
                    .eq(Server::getId, id)
                    .set(Server::getJdk8Home, null)
                    .set(Server::getJdk11Home, null)
                    .set(Server::getJdk17Home, null)
                    .set(Server::getJdk21Home, null)
                    .set(Server::getDefaultJdkMajor, null)
                    .set(Server::getInstallRoot, null)
                    .set(Server::getServicePortStart, null)
                    .set(Server::getServicePortEnd, null));
        }
        if (ssh && remoteCheck) {
            HostMeta meta = readHostMeta(mergeSshInfo(server, request));
            if (meta != null) {
                server.setOsName(meta.osName());
                server.setCpuArch(meta.cpuArch());
                server.setCpuCores(meta.cpuCores());
            }
        }
        serverMapper.updateById(server);

        if (oldType == ServerType.REPO && newType == ServerType.APP) {
            // 从版本库切回服务运行：触发一次 JDK 扫描
            eventPublisher.publishEvent(new ServerRegisteredEvent(id));
        }
    }

    /** 删除。存在运行中或部署中实例的服务器禁止删除，并提示原因（EX-15）。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Server server = getByIdInScopeOrThrow(id);
        for (ServerDeleteChecker checker : deleteCheckers) {
            Optional<String> reason = checker.blockReason(id);
            if (reason.isPresent()) {
                throw new BizException(ServerErrorCode.SERVER_IN_USE, reason.get());
            }
        }
        serverMapper.deleteById(id);
        log.info("已删除服务器 id={} name={}", id, server.getServerName());
    }

    public ServerDetailVO detail(Long id) {
        return toDetailVO(getByIdInScopeOrThrow(id));
    }

    public PageResult<ServerListVO> page(ServerPageQuery query) {
        DataScope scope = dataScopeService.current();
        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        LambdaQueryWrapper<Server> wrapper = Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .and(keyword != null, w -> w.like(Server::getServerName, keyword).or().like(Server::getHostIp, keyword))
                .eq(query.getServerType() != null, Server::getServerType, query.getServerType())
                .eq(query.getAccessType() != null, Server::getAccessType, query.getAccessType())
                .eq(query.getOnlineStatus() != null, Server::getOnlineStatus, query.getOnlineStatus())
                .orderByDesc(Server::getId);
        Page<Server> page = serverMapper.selectPage(Page.of(query.getPageNum(), query.getPageSize()), wrapper);
        List<ServerListVO> list = page.getRecords().stream().map(ServerService::toListVO).toList();
        fillInstanceStats(list);
        fillMetrics(list);
        return PageResult.of(page, list);
    }

    /** 下拉用：全部服务器，只返回列表所需的身份与状态字段 */
    public List<ServerListVO> list() {
        DataScope scope = dataScopeService.current();
        List<Server> servers = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .orderByAsc(Server::getId));
        List<ServerListVO> list = servers.stream().map(ServerService::toListVO).toList();
        fillInstanceStats(list);
        fillMetrics(list);
        return list;
    }

    /** 测试连接：只建立连接并完成认证，不执行任何命令。 */
    public void testConnection(ServerTestConnectionRequest request) {
        if (request.getServerId() != null) {
            Server server = getByIdInScopeOrThrow(request.getServerId());
            try (RemoteChannel channel = channelFactory.open(server)) {
                channel.connect();
            }
            return;
        }
        try (RemoteChannel channel = channelFactory.open(request.toSshInfo())) {
            channel.connect();
        }
    }

    public Server getByIdOrThrow(Long id) {
        Server server = serverMapper.selectById(id);
        if (server == null) {
            throw new BizException(ServerErrorCode.SERVER_NOT_FOUND);
        }
        return server;
    }

    /** 业务接口按 ID 取数：必须落在当前数据范围内 */
    public Server getByIdInScopeOrThrow(Long id) {
        Server server = getByIdOrThrow(id);
        dataScopeService.requireInScope(server.getDepartmentId(), server.getEnvironmentId());
        return server;
    }

    /** 当前部门+环境下的版本库服务器；未配置返回 null */
    public Server findRepoServer() {
        DataScope scope = dataScopeService.current();
        return findRepoServer(scope.departmentId(), scope.environmentId());
    }

    public Server findRepoServer(Long departmentId, Long environmentId) {
        List<Server> repos = serverMapper.selectList(Wrappers.<Server>lambdaQuery()
                .eq(Server::getServerType, ServerType.REPO)
                .eq(Server::getDepartmentId, departmentId)
                .eq(Server::getEnvironmentId, environmentId)
                .eq(Server::getOnlineStatus, OnlineStatus.ONLINE)
                .orderByAsc(Server::getId)
                .last("LIMIT 1"));
        return repos.isEmpty() ? null : repos.get(0);
    }

    // ---- 私有方法 ----

    private void fillInstanceStats(List<ServerListVO> list) {
        if (list.isEmpty()) {
            return;
        }
        ServerInstanceStatsProvider provider = statsProvider.getIfAvailable();
        if (provider == null) {
            return;
        }
        List<Long> ids = list.stream().map(ServerListVO::getId).toList();
        Map<Long, ServerInstanceStatsProvider.ServerInstanceStats> stats =
                Optional.ofNullable(provider.statsOf(ids)).orElse(Collections.emptyMap());
        for (ServerListVO vo : list) {
            ServerInstanceStatsProvider.ServerInstanceStats stat = stats.get(vo.getId());
            if (stat != null) {
                vo.setInstanceCount(stat.total());
                vo.setRunningCount(stat.running());
            }
        }
    }

    private void fillMetrics(List<ServerListVO> list) {
        if (list.isEmpty()) {
            return;
        }
        List<Long> ids = list.stream().map(ServerListVO::getId).toList();
        Map<Long, MetricLatest> latest = metricService.latestOf(ids);
        for (ServerListVO vo : list) {
            MetricLatest metric = latest.get(vo.getId());
            if (metric == null) {
                continue;
            }
            vo.setCpuUsage(metric.cpuUsage());
            vo.setMemUsage(metric.memUsage());
            vo.setMemTotalMb(metric.memTotalMb());
            vo.setMemUsedMb(metric.memUsedMb());
            vo.setDiskUsage(metric.diskUsage());
            vo.setDiskTotalMb(metric.diskTotalMb());
            vo.setDiskUsedMb(metric.diskUsedMb());
        }
    }

    private void checkNameUnique(String name, Long excludeId, DataScope scope) {
        Long count = serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .eq(Server::getServerName, name)
                .eq(Server::getDepartmentId, scope.departmentId())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .ne(excludeId != null, Server::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ServerErrorCode.SERVER_NAME_DUPLICATED);
        }
    }

    private void checkRepoUnique(Long excludeId, DataScope scope) {
        Long count = serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .eq(Server::getServerType, ServerType.REPO)
                .eq(Server::getDepartmentId, scope.departmentId())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .ne(excludeId != null, Server::getId, excludeId));
        if (count != null && count > 0) {
            throw BizException.paramError("当前部门+环境下制品库服务器只能有一台");
        }
    }

    private static void checkRepoSshOnly(AccessType accessType) {
        if (accessType == null || !accessType.isSsh()) {
            throw BizException.paramError("制品库服务器必须配置 SSH 凭证，上传走 SFTP");
        }
    }

    private static void checkRootFormat(String root, String label) {
        if (!PathUtil.isSafeAbsolutePath(root)) {
            if ("实例安装目录".equals(label)) {
                throw new BizException(ServerErrorCode.INSTALL_ROOT_INVALID);
            }
            throw BizException.paramError(label + "必须是安全的绝对路径，只能包含字母、数字和 / . - _");
        }
    }

    /**
     * 连接服务器并确认目录存在或可创建、且可写（PRD EX-23）。
     *
     * @param installRoot true 表示实例安装目录（用 20023），false 表示版本库根目录
     */
    private void checkPathWritable(SshConnectInfo info, String path, String serverName, boolean installRoot) {
        try (RemoteChannel channel = channelFactory.open(info)) {
            channel.connect();
            var result = channel.execute(new RemoteCommand.DirWriteTest(path));
            if (!result.isOk()) {
                log.warn("目录不可写 dir={} exit={} err={}", path, result.exitStatus(), result.stderr());
                if (installRoot) {
                    throw new BizException(ServerErrorCode.INSTALL_ROOT_UNWRITABLE,
                            ServerErrorCode.INSTALL_ROOT_UNWRITABLE.format(serverName));
                }
                throw BizException.paramError("制品库存放根目录不可写，请检查权限：" + path);
            }
        }
    }

    /** SSH 主机信息快照；采集失败不影响主流程，列表页显示为空 */
    private HostMeta readHostMeta(SshConnectInfo info) {
        try (RemoteChannel channel = channelFactory.open(info)) {
            channel.connect();
            return HostMeta.parse(channel.execute(new RemoteCommand.SystemInfo()));
        } catch (Exception e) {
            log.warn("采集主机信息失败 {}：{}", info, e.getMessage());
            return null;
        }
    }

    /**
     * 默认实例安装目录 {homeDir}/.opsdeck；homeDir 不是安全绝对路径时返回 null。
     * 供 SSH 通道、Agent 通道与 Agent 注册共用。
     */
    public static String defaultInstallRoot(String homeDir) {
        if (!PathUtil.isSafeAbsolutePath(homeDir)) {
            return null;
        }
        return PathUtil.normalizeDir(homeDir) + "/" + DEFAULT_INSTALL_DIR;
    }

    private String resolveDefaultInstallRoot(SshConnectInfo info) {
        try (RemoteChannel channel = channelFactory.open(info)) {
            channel.connect();
            return homeInstallRoot(channel.execute(new RemoteCommand.HomeDir()));
        }
    }

    private String resolveDefaultInstallRoot(Server server) {
        try (RemoteChannel channel = channelFactory.open(server)) {
            channel.connect();
            return homeInstallRoot(channel.execute(new RemoteCommand.HomeDir()));
        }
    }

    private static String homeInstallRoot(ExecResult result) {
        String home = null;
        if (result != null && result.isOk() && result.stdout() != null) {
            home = result.stdout().lines().findFirst().orElse("").trim();
        }
        String installRoot = defaultInstallRoot(home);
        if (installRoot == null) {
            throw new BizException(ServerErrorCode.HOME_DIR_UNRESOLVED);
        }
        return installRoot;
    }

    /** 用编辑表单的内容覆盖已保存的连接信息：留空的凭证沿用库里的密文 */
    private SshConnectInfo mergeSshInfo(Server server, ServerUpdateRequest request) {
        String secret = request.hasNewSecret()
                ? request.plainAuthSecret()
                : CryptoUtil.decrypt(server.getAuthSecret());
        String passphrase = request.hasNewPassphrase()
                ? request.plainKeyPassphrase()
                : CryptoUtil.decrypt(server.getKeyPassphrase());
        return new SshConnectInfo(request.getHostIp(), request.getAccessPort(), request.getSshUser(),
                server.getAccessType(), secret, passphrase);
    }

    private static ServerListVO toListVO(Server server) {
        ServerListVO vo = new ServerListVO();
        fillListVO(vo, server);
        return vo;
    }

    private static ServerDetailVO toDetailVO(Server server) {
        ServerDetailVO vo = new ServerDetailVO();
        fillListVO(vo, server);
        vo.setSshUser(server.getSshUser());
        vo.setHasAuthSecret(StringUtils.hasText(server.getAuthSecret()));
        vo.setHasKeyPassphrase(StringUtils.hasText(server.getKeyPassphrase()));
        vo.setAgentId(server.getAgentId());
        vo.setFailCount(server.getFailCount());
        vo.setLastHeartbeatTime(server.getLastHeartbeatTime());
        vo.setCpuCores(server.getCpuCores());
        vo.setJdk8Home(server.getJdk8Home());
        vo.setJdk11Home(server.getJdk11Home());
        vo.setJdk17Home(server.getJdk17Home());
        vo.setJdk21Home(server.getJdk21Home());
        vo.setHasRepoRoot(server.hasRepoRoot());
        vo.setUpdateTime(server.getUpdateTime());
        return vo;
    }

    private static void fillListVO(ServerListVO vo, Server server) {
        vo.setId(server.getId());
        vo.setServerName(server.getServerName());
        vo.setHostIp(server.getHostIp());
        vo.setServerType(server.getServerType() == null ? ServerType.APP : server.getServerType());
        vo.setAccessType(server.getAccessType());
        vo.setAccessPort(server.getAccessPort());
        vo.setOnlineStatus(server.getOnlineStatus() == null ? OnlineStatus.OFFLINE : server.getOnlineStatus());
        vo.setCpuArch(server.getCpuArch());
        vo.setOsName(server.getOsName());
        vo.setInstallRoot(server.getInstallRoot());
        vo.setInstallRootConfigured(server.hasInstallRoot());
        vo.setServicePortStart(server.getServicePortStart());
        vo.setServicePortEnd(server.getServicePortEnd());
        vo.setRepoRoot(server.getRepoRoot());
        vo.setDefaultJdkMajor(server.getDefaultJdkMajor());
        vo.setAgentVersion(server.getAgentVersion());
        vo.setCreateTime(server.getCreateTime());
    }
}
