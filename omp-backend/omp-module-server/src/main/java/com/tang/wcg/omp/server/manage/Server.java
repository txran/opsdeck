package com.tang.wcg.omp.server.manage;

import com.baomidou.mybatisplus.annotation.TableName;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务器（表 omp_server）。下划线字段由 MyBatis-Plus 自动映射为小驼峰。
 * <p>
 * 注意：实体的 authSecret、agentToken 是密文，禁止直接作为接口返回对象；返回一律用 VO。
 */
@Getter
@Setter
@TableName("omp_server")
public class Server extends BaseEntity {

    private String serverName;
    private String hostIp;

    /** 接入方式，按 @EnumValue 的编码存取 */
    private AccessType accessType;

    private Integer sshPort;
    private String sshUser;

    /** SSH 密码或私钥密文，任何返回对象不得携带 */
    private String authSecret;

    /** 私钥口令密文 */
    private String keyPassphrase;

    private String agentId;

    /** Agent 访问令牌密文，任何返回对象不得携带 */
    private String agentToken;

    private String agentVersion;
    private Long defaultJdkId;

    /** 在线状态 */
    private OnlineStatus onlineStatus;

    /** SSH 连续失败次数 */
    private Integer failCount;
    private LocalDateTime lastHeartbeatTime;
    private String osName;
    private String cpuArch;
    private Integer cpuCores;
    private Long memTotalMb;
    private Long diskTotalMb;

    /** 实例安装目录（绝对路径），为空时该服务器不可部署（ADR-013） */
    private String installRoot;

    private String groupName;
    private String tags;
    private String remark;

    /** 是否已配置实例安装目录 */
    public boolean hasInstallRoot() {
        return installRoot != null && !installRoot.isBlank();
    }
}
