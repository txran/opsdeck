package com.tang.wcg.opsdeck.server.channel;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.server.manage.AccessType;
import com.tang.wcg.opsdeck.server.manage.ServerErrorCode;

/**
 * 一次 SSH 连接所需的信息。secret 与 passphrase 都是明文，只在内存中短暂存在，不落库、不打日志。
 *
 * @param host        IP 或主机名
 * @param port        SSH 端口
 * @param user        SSH 用户名
 * @param authType    SSH_PASSWORD 或 SSH_KEY
 * @param secret      密码或私钥内容（PEM 文本）
 * @param passphrase  私钥口令，可为 null
 */
public record SshConnectInfo(String host, int port, String user, AccessType authType,
                             String secret, String passphrase) {

    public SshConnectInfo {
        if (host == null || host.isBlank()) {
            throw BizException.paramError("服务器地址不能为空");
        }
        if (user == null || user.isBlank()) {
            throw BizException.paramError("SSH 用户名不能为空");
        }
        if (authType != AccessType.SSH_PASSWORD && authType != AccessType.SSH_KEY) {
            throw BizException.paramError("SSH 模式只支持密码或私钥认证：" + authType);
        }
        if (secret == null || secret.isBlank()) {
            throw BizException.paramError(authType == AccessType.SSH_KEY ? "私钥不能为空" : "密码不能为空");
        }
        if (port < 1 || port > 65535) {
            throw BizException.paramError("SSH 端口必须在 1 到 65535 之间");
        }
    }

    @Override
    public String toString() {
        // 凭证不进入任何日志
        return "SshConnectInfo[" + user + "@" + host + ":" + port + ", " + authType + "]";
    }

    /** 失败原因，用于把底层异常翻译成明确的错误码。 */
    public BizException authFailed() {
        return new BizException(ServerErrorCode.AUTH_FAILED);
    }
}
