package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;
import com.tang.wcg.opsdeck.common.util.CryptoUtil;
import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.common.util.Sm2Util;
import com.tang.wcg.opsdeck.server.channel.SshConnectInfo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增服务器（SSH 模式，PRD FR-01）。Agent 模式的服务器由注册接口自动创建。
 * <p>
 * APP 必须填实例安装目录；REPO 必须填版本库存放根目录且必须是 SSH 接入。
 */
@Data
public class ServerCreateRequest {

    @NotBlank(message = "服务器名称不能为空")
    @Size(max = 64, message = "服务器名称最多 64 个字符")
    private String serverName;

    @NotBlank(message = "IP 不能为空")
    @Size(max = 64, message = "IP 最多 64 个字符")
    private String hostIp;

    @NotNull(message = "服务器类型不能为空")
    private ServerType serverType = ServerType.APP;

    /** SSH_PASSWORD 或 SSH_KEY */
    @NotNull(message = "认证方式不能为空")
    private AccessType accessType;

    @NotNull(message = "接入端口不能为空")
    @Min(value = 1, message = "接入端口必须在 1 到 65535 之间")
    @Max(value = 65535, message = "接入端口必须在 1 到 65535 之间")
    private Integer accessPort;

    @NotBlank(message = "SSH 用户名不能为空")
    @Size(max = 64, message = "SSH 用户名最多 64 个字符")
    @Pattern(regexp = "[A-Za-z0-9._-]+", message = "SSH 用户名只能包含字母、数字和 . _ -")
    private String sshUser;

    /** 密码（密码方式）或私钥内容（密钥方式），明文传输，落库前加密 */
    @NotBlank(message = "密码或私钥不能为空")
    private String authSecret;

    /** 私钥口令，可选 */
    private String keyPassphrase;

    /** 实例安装目录，APP 必填（ADR-013） */
    @Size(max = 255, message = "实例安装目录最多 255 个字符")
    private String installRoot;

    /** 服务端口池起始端口，APP 必填 */
    private Integer servicePortStart;

    /** 服务端口池结束端口，APP 必填 */
    private Integer servicePortEnd;

    /** 版本库存放根目录，REPO 必填（ADR-014） */
    @Size(max = 255, message = "制品库存放根目录最多 255 个字符")
    private String repoRoot;

    public SshConnectInfo toSshInfo() {
        if (accessType == null || !accessType.isSsh()) {
            throw BizException.paramError("Agent 模式的服务器通过注册码接入，不能手工新增");
        }
        return new SshConnectInfo(hostIp, accessPort, sshUser, accessType,
                plainAuthSecret(), plainKeyPassphrase());
    }

    /** 解密前端提交的口令：SM2 密文还原；明文（脚本直连）原样返回。 */
    public String plainAuthSecret() {
        return Sm2Util.unwrap(authSecret);
    }

    public String plainKeyPassphrase() {
        return Sm2Util.unwrap(keyPassphrase);
    }

    public String encryptedSecret() {
        return CryptoUtil.encrypt(plainAuthSecret());
    }

    public String encryptedPassphrase() {
        return CryptoUtil.encrypt(plainKeyPassphrase());
    }

    public boolean hasValidInstallRoot() {
        return PathUtil.isSafeAbsolutePath(installRoot);
    }

    public boolean hasValidRepoRoot() {
        return PathUtil.isSafeAbsolutePath(repoRoot);
    }
}
