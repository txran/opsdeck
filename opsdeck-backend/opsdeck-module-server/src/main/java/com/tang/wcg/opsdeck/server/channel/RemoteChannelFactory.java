package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.common.config.OpsdeckProperties;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.common.work.WorkDirs;
import com.tang.wcg.opsdeck.server.agent.AgentHttpClient;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.Server;
import org.springframework.stereotype.Component;

/**
 * 按服务器的接入方式创建通道：SSH 模式建 SSH 连接，Agent 模式走平台直连 HTTP。
 */
@Component
public class RemoteChannelFactory {

    private final OpsdeckProperties properties;
    private final WorkDirs workDirs;
    private final AgentHttpClient agentHttpClient;
    private final KnownHostsStore knownHosts;

    public RemoteChannelFactory(OpsdeckProperties properties, WorkDirs workDirs, AgentHttpClient agentHttpClient) {
        this.properties = properties;
        this.workDirs = workDirs;
        this.agentHttpClient = agentHttpClient;
        this.knownHosts = new KnownHostsStore(workDirs.knownHostsFile());
    }

    /** 用已保存的服务器打开通道，凭证在这里解密，解密后的明文不出本方法。 */
    public RemoteChannel open(Server server) {
        if (server.getAccessType() == AccessType.AGENT) {
            return new AgentChannel(server, agentHttpClient, properties);
        }
        return new SshChannel(sshInfoOf(server), properties,
                knownHosts.verifierFor(server.getHostIp(), server.getAccessPort()));
    }

    /** 用尚未保存的表单内容打开通道（测试连接、保存前校验） */
    public RemoteChannel open(SshConnectInfo info) {
        return new SshChannel(info, properties, knownHosts.verifierFor(info.host(), info.port()));
    }

    /** 已保存服务器的 SSH 连接信息（含明文凭证，只在内存中使用） */
    public SshConnectInfo sshInfoOf(Server server) {
        return new SshConnectInfo(server.getHostIp(), server.getAccessPort(), server.getSshUser(),
                server.getAccessType(),
                CryptoUtil.decrypt(server.getAuthSecret()),
                CryptoUtil.decrypt(server.getKeyPassphrase()));
    }

    public KnownHostsStore knownHosts() {
        return knownHosts;
    }
}
