package com.tang.wcg.opsdeck.server.manage;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务器（表 opsdeck_server）。下划线字段由 MyBatis-Plus 自动映射为小驼峰。
 * <p>
 * 只存「身份与配置」：在线状态是投影列，容量与使用率归 opsdeck_server_metric。
 * 注意：实体的 authSecret、agentToken 是密文，禁止直接作为接口返回对象；返回一律用 VO。
 */
@Getter
@Setter
@TableName("opsdeck_server")
public class Server extends BaseEntity {

    /** 归属部门 */
    private Long departmentId;

    /** 归属环境 */
    private Long environmentId;

    private String serverName;
    private String hostIp;

    /** APP 服务运行 / REPO 版本库 */
    private ServerType serverType;

    /** 接入方式，按 @EnumValue 的编码存取 */
    private AccessType accessType;

    /** 接入端口：SSH 时为 SSH 端口，AGENT 时为 Agent HTTP 端口 */
    private Integer accessPort;

    private String sshUser;

    /** SSH 密码或私钥密文，任何返回对象不得携带 */
    private String authSecret;

    /** 私钥口令密文 */
    private String keyPassphrase;

    private String agentId;

    /** Agent 访问令牌密文（SM4，平台要带它调 Agent），任何返回对象不得携带 */
    private String agentToken;

    private String agentVersion;

    /** 在线状态，由平台探活写入 */
    private OnlineStatus onlineStatus;

    /** 连续连接失败次数 */
    private Integer failCount;
    private LocalDateTime lastHeartbeatTime;
    private String osName;
    private String cpuArch;
    private Integer cpuCores;

    /** JDK 的 JAVA_HOME，留空表示该主版本不可用 */
    private String jdk8Home;
    private String jdk11Home;
    private String jdk17Home;
    private String jdk21Home;

    /** 默认 JDK 主版本：8/11/17/21 */
    private Integer defaultJdkMajor;

    /** 实例安装目录（绝对路径），仅 APP 有效；为空时该服务器不可部署（ADR-013） */
    private String installRoot;

    /** 服务端口池起始端口，仅 APP 有效 */
    private Integer servicePortStart;

    /** 服务端口池结束端口，仅 APP 有效 */
    private Integer servicePortEnd;

    /** 版本库存放根目录（绝对路径），仅 REPO 有效 */
    private String repoRoot;

    public boolean isApp() {
        return serverType == ServerType.APP;
    }

    public boolean isRepo() {
        return serverType == ServerType.REPO;
    }

    /** 是否已配置实例安装目录 */
    public boolean hasInstallRoot() {
        return installRoot != null && !installRoot.isBlank();
    }

    public boolean hasRepoRoot() {
        return repoRoot != null && !repoRoot.isBlank();
    }

    /** 指定主版本的 JAVA_HOME；不支持的主版本或未配置时返回 null */
    public String jdkHome(int major) {
        return switch (major) {
            case 8 -> jdk8Home;
            case 11 -> jdk11Home;
            case 17 -> jdk17Home;
            case 21 -> jdk21Home;
            default -> null;
        };
    }

    /** 默认 JDK 的 JAVA_HOME；未选择或对应列为空时返回 null */
    public String defaultJdkHome() {
        return defaultJdkMajor == null ? null : jdkHome(defaultJdkMajor);
    }
}
