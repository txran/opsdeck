package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.Sm2Util;
import com.tang.wcg.opsdeck.server.channel.SshConnectInfo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 测试连接（PRD FR-01）：未保存的表单也可以测。
 */
@Data
public class ServerTestConnectionRequest {

    @NotBlank(message = "IP 不能为空")
    private String hostIp;

    @NotNull(message = "接入端口不能为空")
    @Min(value = 1, message = "接入端口必须在 1 到 65535 之间")
    @Max(value = 65535, message = "接入端口必须在 1 到 65535 之间")
    private Integer accessPort;

    @NotBlank(message = "SSH 用户名不能为空")
    private String sshUser;

    /** SSH_PASSWORD 或 SSH_KEY */
    @NotNull(message = "认证方式不能为空")
    private AccessType accessType;

    private String authSecret;
    private String keyPassphrase;

    public SshConnectInfo toSshInfo() {
        if (accessType != null && !accessType.isSsh()) {
            throw BizException.paramError("测试连接只支持密码或私钥认证");
        }
        return new SshConnectInfo(hostIp, accessPort, sshUser, accessType,
                Sm2Util.unwrap(authSecret), Sm2Util.unwrap(keyPassphrase));
    }
}
