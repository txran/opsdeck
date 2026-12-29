package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.Sm2Util;
import com.tang.wcg.opsdeck.server.channel.SshConnectInfo;
import lombok.Data;

/**
 * 测试连接（PRD FR-01）：未保存的表单也可以测。
 */
@Data
public class ServerTestConnectionRequest {

    /** 已保存服务器的 ID：Agent 服务器没有 SSH 凭证，测试连接时用它走已保存的接入信息 */
    private Long serverId;

    private String hostIp;

    private Integer accessPort;

    private String sshUser;

    /** SSH_PASSWORD 或 SSH_KEY */
    private AccessType accessType;

    private String authSecret;
    private String keyPassphrase;

    public SshConnectInfo toSshInfo() {
        if (hostIp == null || hostIp.isBlank()) {
            throw BizException.paramError("IP 不能为空");
        }
        if (accessPort == null || accessPort < 1 || accessPort > 65535) {
            throw BizException.paramError("接入端口必须在 1 到 65535 之间");
        }
        if (sshUser == null || sshUser.isBlank()) {
            throw BizException.paramError("SSH 用户名不能为空");
        }
        if (accessType == null || !accessType.isSsh()) {
            throw BizException.paramError("测试连接只支持密码或私钥认证");
        }
        return new SshConnectInfo(hostIp, accessPort, sshUser, accessType,
                Sm2Util.unwrap(authSecret), Sm2Util.unwrap(keyPassphrase));
    }
}
