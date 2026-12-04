package com.tang.wcg.omp.server.manage;

import com.tang.wcg.omp.common.exception.BizException;
import com.tang.wcg.omp.common.util.CryptoUtil;
import com.tang.wcg.omp.common.util.PathUtil;
import com.tang.wcg.omp.common.util.Sm2Util;
import com.tang.wcg.omp.server.channel.SshConnectInfo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增服务器（SSH 模式，PRD FR-01）。
 * Agent 模式的服务器由 Agent 注册时自动生成记录，不走本接口。
 */
@Data
public class ServerCreateRequest {

    @NotBlank(message = "服务器名称不能为空")
    @Size(max = 64, message = "服务器名称最多 64 个字符")
    private String serverName;

    @NotBlank(message = "IP 不能为空")
    @Size(max = 64, message = "IP 最多 64 个字符")
    private String hostIp;

    /** SSH_PASSWORD 或 SSH_KEY */
    @NotNull(message = "认证方式不能为空")
    private AccessType accessType;

    @NotNull(message = "SSH 端口不能为空")
    @Min(value = 1, message = "SSH 端口必须在 1 到 65535 之间")
    @Max(value = 65535, message = "SSH 端口必须在 1 到 65535 之间")
    private Integer sshPort = 22;

    @NotBlank(message = "SSH 用户名不能为空")
    @Size(max = 64, message = "SSH 用户名最多 64 个字符")
    @Pattern(regexp = "[A-Za-z0-9._-]+", message = "SSH 用户名只能包含字母、数字和 . _ -")
    private String sshUser;

    /** 密码（密码方式）或私钥内容（密钥方式），明文传输，落库前加密 */
    @NotBlank(message = "密码或私钥不能为空")
    private String authSecret;

    /** 私钥口令，可选 */
    private String keyPassphrase;

    /** 实例安装目录，绝对路径（ADR-013） */
    @NotBlank(message = "实例安装目录不能为空")
    @Size(max = 255, message = "实例安装目录最多 255 个字符")
    private String installRoot;

    @Size(max = 64, message = "分组最多 64 个字符")
    private String groupName;

    @Size(max = 255, message = "标签最多 255 个字符")
    private String tags;

    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;

    /** 转成 SSH 连接信息（凭证仍是明文，只在内存中使用） */
    public SshConnectInfo toSshInfo() {
        if (accessType != null && !accessType.isSsh()) {
            throw BizException.paramError("Agent 模式的服务器通过注册码接入，不能手工新增");
        }
        return new SshConnectInfo(hostIp, sshPort == null ? 22 : sshPort, sshUser, accessType,
                plainAuthSecret(), plainKeyPassphrase());
    }

    /**
     * 解密前端提交的口令：浏览器用平台下发的 SM2 公钥加密，这里用私钥还原。
     * 不是 SM2 密文（脚本直连、联调用例）时原样返回。
     */
    public String plainAuthSecret() {
        return Sm2Util.unwrap(authSecret);
    }

    public String plainKeyPassphrase() {
        return Sm2Util.unwrap(keyPassphrase);
    }

    /** 落库前的凭证密文（SM4-GCM） */
    public String encryptedSecret() {
        return CryptoUtil.encrypt(plainAuthSecret());
    }

    public String encryptedPassphrase() {
        return CryptoUtil.encrypt(plainKeyPassphrase());
    }

    /** 实例安装目录必须是安全的绝对路径（PRD FR-01：保存时校验） */
    public boolean hasValidInstallRoot() {
        return PathUtil.isSafeAbsolutePath(installRoot);
    }
}
