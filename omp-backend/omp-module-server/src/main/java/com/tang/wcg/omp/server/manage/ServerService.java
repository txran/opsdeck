package com.tang.wcg.omp.server.manage;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.result.PageResult;
import com.tang.wcg.omp.common.util.CryptoUtil;
import com.tang.wcg.omp.common.util.PathUtil;
import com.tang.wcg.omp.server.channel.RemoteChannel;
import com.tang.wcg.omp.server.channel.RemoteChannelFactory;
import com.tang.wcg.omp.server.channel.RemoteCommand;
import com.tang.wcg.omp.server.channel.SshConnectInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

/**
 * 服务器管理（PRD FR-01、FR-03）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServerService {

    private final ServerMapper serverMapper;
    private final RemoteChannelFactory channelFactory;
    private final List<ServerDeleteChecker> deleteCheckers;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    /**
     * 新增（SSH 模式）。流程：本地校验 → 名称查重 → 连接服务器并检查实例安装目录可写 → 落库。
     * 远程检查放在落库之前，不满足时拒绝保存（PRD FR-01）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(ServerCreateRequest request) {
        SshConnectInfo info = request.toSshInfo();
        checkInstallRootFormat(request.getInstallRoot());
        checkNameUnique(request.getServerName(), null);

        checkInstallRootWritable(info, PathUtil.normalizeDir(request.getInstallRoot()), request.getServerName());

        Server server = new Server();
        server.setServerName(request.getServerName());
        server.setHostIp(request.getHostIp());
        server.setAccessType(request.getAccessType());
        server.setSshPort(request.getSshPort());
        server.setSshUser(request.getSshUser());
        server.setAuthSecret(request.encryptedSecret());
        server.setKeyPassphrase(request.encryptedPassphrase());
        server.setOnlineStatus(OnlineStatus.OFFLINE);
        server.setFailCount(0);
        server.setInstallRoot(PathUtil.normalizeDir(request.getInstallRoot()));
        server.setGroupName(emptyToNull(request.getGroupName()));
        server.setTags(emptyToNull(request.getTags()));
        server.setRemark(emptyToNull(request.getRemark()));
        serverMapper.insert(server);

        // 事务提交后自动触发一次 JDK 扫描（PRD FR-01、FR-04）
        eventPublisher.publishEvent(new ServerRegisteredEvent(server.getId()));
        return server.getId();
    }

    /** 编辑。密码或私钥留空表示不修改；Agent 模式只允许改名称、安装目录、分组、标签、备注。 */
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, ServerUpdateRequest request) {
        Server server = getByIdOrThrow(id);
        checkInstallRootFormat(request.getInstallRoot());
        checkNameUnique(request.getServerName(), id);

        String installRoot = PathUtil.normalizeDir(request.getInstallRoot());
        boolean installRootChanged = !installRoot.equals(server.getInstallRoot());
        boolean credentialChanged = request.hasNewSecret();

        if (server.getAccessType().isSsh()) {
            if (!StringUtils.hasText(request.getSshUser())) {
                throw BizException.paramError("SSH 用户名不能为空");
            }
            boolean needRemoteCheck = installRootChanged || credentialChanged
                    || !request.getHostIp().equals(server.getHostIp())
                    || !request.getSshPort().equals(server.getSshPort())
                    || !request.getSshUser().equals(server.getSshUser());
            if (needRemoteCheck) {
                SshConnectInfo info = mergeSshInfo(server, request);
                checkInstallRootWritable(info, installRoot, request.getServerName());
            }
            server.setHostIp(request.getHostIp());
            server.setSshPort(request.getSshPort());
            server.setSshUser(request.getSshUser());
            if (credentialChanged) {
                server.setAuthSecret(CryptoUtil.encrypt(request.plainAuthSecret()));
            }
            if (request.hasNewPassphrase()) {
                server.setKeyPassphrase(CryptoUtil.encrypt(request.plainKeyPassphrase()));
            }
        }
        server.setServerName(request.getServerName());
        server.setInstallRoot(installRoot);
        server.setGroupName(emptyToNull(request.getGroupName()));
        server.setTags(emptyToNull(request.getTags()));
        server.setRemark(emptyToNull(request.getRemark()));
        serverMapper.updateById(server);
    }

    /** 删除。存在运行中或部署中实例的服务器禁止删除，并提示原因（EX-15）。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Server server = getByIdOrThrow(id);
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
        return toDetailVO(getByIdOrThrow(id));
    }

    public PageResult<ServerListVO> page(ServerPageQuery query) {
        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        LambdaQueryWrapper<Server> wrapper = Wrappers.<Server>lambdaQuery()
                .and(keyword != null, w -> w.like(Server::getServerName, keyword).or().like(Server::getHostIp, keyword))
                .eq(query.getAccessType() != null, Server::getAccessType, query.getAccessType())
                .eq(query.getOnlineStatus() != null, Server::getOnlineStatus, query.getOnlineStatus())
                .eq(StringUtils.hasText(query.getGroupName()), Server::getGroupName, query.getGroupName())
                .orderByDesc(Server::getId);
        Page<Server> page = serverMapper.selectPage(Page.of(query.getPageNum(), query.getPageSize()), wrapper);
        List<ServerListVO> list = page.getRecords().stream().map(ServerService::toListVO).toList();
        return PageResult.of(page, list);
    }

    /** 测试连接：只建立连接并完成认证，不执行任何命令。失败原因由通道抛出（无法连接 / 认证失败 / 主机密钥变更）。 */
    public void testConnection(ServerTestConnectionRequest request) {
        SshConnectInfo info = request.toSshInfo();
        try (RemoteChannel channel = channelFactory.open(info)) {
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

    // ---- 私有方法 ----

    private void checkNameUnique(String name, Long excludeId) {
        Long count = serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .eq(Server::getServerName, name)
                .ne(excludeId != null, Server::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ServerErrorCode.SERVER_NAME_DUPLICATED);
        }
    }

    private static void checkInstallRootFormat(String installRoot) {
        if (!PathUtil.isSafeAbsolutePath(installRoot)) {
            throw new BizException(ServerErrorCode.INSTALL_ROOT_INVALID);
        }
    }

    /**
     * 连接服务器并确认实例安装目录存在或可创建、且可写（PRD FR-01、EX-23）。
     * 连接失败、认证失败直接抛出对应错误码；目录不可写抛 20023。
     */
    private void checkInstallRootWritable(SshConnectInfo info, String installRoot, String serverName) {
        try (RemoteChannel channel = channelFactory.open(info)) {
            channel.connect();
            var result = channel.execute(new RemoteCommand.DirWriteTest(installRoot));
            if (!result.isOk()) {
                log.warn("实例安装目录不可写 dir={} exit={} err={}", installRoot, result.exitStatus(), result.stderr());
                throw new BizException(ServerErrorCode.INSTALL_ROOT_UNWRITABLE,
                        ServerErrorCode.INSTALL_ROOT_UNWRITABLE.format(serverName));
            }
        }
    }

    /** 用编辑表单的内容覆盖已保存的连接信息：留空的凭证沿用库里的密文 */
    private SshConnectInfo mergeSshInfo(Server server, ServerUpdateRequest request) {
        String secret = request.hasNewSecret()
                ? request.plainAuthSecret()
                : CryptoUtil.decrypt(server.getAuthSecret());
        String passphrase = request.hasNewPassphrase()
                ? request.plainKeyPassphrase()
                : CryptoUtil.decrypt(server.getKeyPassphrase());
        return new SshConnectInfo(request.getHostIp(), request.getSshPort(), request.getSshUser(),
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
        vo.setSshPort(server.getSshPort());
        vo.setSshUser(server.getSshUser());
        vo.setHasAuthSecret(StringUtils.hasText(server.getAuthSecret()));
        vo.setHasKeyPassphrase(StringUtils.hasText(server.getKeyPassphrase()));
        vo.setAgentId(server.getAgentId());
        vo.setAgentVersion(server.getAgentVersion());
        vo.setDefaultJdkId(server.getDefaultJdkId());
        vo.setFailCount(server.getFailCount());
        vo.setLastHeartbeatTime(server.getLastHeartbeatTime());
        vo.setCpuCores(server.getCpuCores());
        vo.setMemTotalMb(server.getMemTotalMb());
        vo.setDiskTotalMb(server.getDiskTotalMb());
        vo.setRemark(server.getRemark());
        vo.setUpdateTime(server.getUpdateTime());
        return vo;
    }

    private static void fillListVO(ServerListVO vo, Server server) {
        vo.setId(server.getId());
        vo.setServerName(server.getServerName());
        vo.setHostIp(server.getHostIp());
        vo.setAccessType(server.getAccessType());
        vo.setOnlineStatus(server.getOnlineStatus() == null ? OnlineStatus.OFFLINE : server.getOnlineStatus());
        vo.setCpuArch(server.getCpuArch());
        vo.setOsName(server.getOsName());
        vo.setInstallRoot(server.getInstallRoot());
        vo.setInstallRootConfigured(server.hasInstallRoot());
        vo.setGroupName(server.getGroupName());
        vo.setTags(server.getTags());
        vo.setCreateTime(server.getCreateTime());
    }

    private static String emptyToNull(String text) {
        return StringUtils.hasText(text) ? text.trim() : null;
    }
}
