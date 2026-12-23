package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.util.PathUtil;
import com.tang.wcg.opsdeck.common.util.Sm2Util;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 编辑服务器（PRD FR-03）。密码或私钥留空表示不修改（技术设计第十章「编辑语义」）。
 * 接入方式创建后不可改；服务器类型可在 APP / REPO 间切换。
 */
@Data
public class ServerUpdateRequest {

    @NotBlank(message = "服务器名称不能为空")
    @Size(max = 64, message = "服务器名称最多 64 个字符")
    private String serverName;

    @NotBlank(message = "IP 不能为空")
    @Size(max = 64, message = "IP 最多 64 个字符")
    private String hostIp;

    @NotNull(message = "服务器类型不能为空")
    private ServerType serverType;

    @NotNull(message = "接入端口不能为空")
    @Min(value = 1, message = "接入端口必须在 1 到 65535 之间")
    @Max(value = 65535, message = "接入端口必须在 1 到 65535 之间")
    private Integer accessPort;

    /** SSH 用户名：SSH 模式必填，Agent 模式无意义（由服务层按接入方式校验） */
    @Size(max = 64, message = "SSH 用户名最多 64 个字符")
    @Pattern(regexp = "^$|[A-Za-z0-9._-]+", message = "SSH 用户名只能包含字母、数字和 . _ -")
    private String sshUser;

    /** 留空表示不修改密码或私钥 */
    private String authSecret;

    /** 留空表示不修改私钥口令 */
    private String keyPassphrase;

    /** 实例安装目录，APP 必填 */
    @Size(max = 255, message = "实例安装目录最多 255 个字符")
    private String installRoot;

    /** 服务端口池起始端口，APP 必填 */
    private Integer servicePortStart;

    /** 服务端口池结束端口，APP 必填 */
    private Integer servicePortEnd;

    /** 版本库存放根目录，REPO 必填 */
    @Size(max = 255, message = "制品库存放根目录最多 255 个字符")
    private String repoRoot;

    public boolean hasNewSecret() {
        return authSecret != null && !authSecret.isBlank();
    }

    public boolean hasNewPassphrase() {
        return keyPassphrase != null && !keyPassphrase.isBlank();
    }

    public String plainAuthSecret() {
        return Sm2Util.unwrap(authSecret);
    }

    public String plainKeyPassphrase() {
        return Sm2Util.unwrap(keyPassphrase);
    }

    public boolean hasValidInstallRoot() {
        return PathUtil.isSafeAbsolutePath(installRoot);
    }

    public boolean hasValidRepoRoot() {
        return PathUtil.isSafeAbsolutePath(repoRoot);
    }
}
