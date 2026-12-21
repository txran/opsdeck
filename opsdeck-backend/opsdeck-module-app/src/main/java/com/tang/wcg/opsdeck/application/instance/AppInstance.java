package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tang.wcg.opsdeck.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 服务实例（表 opsdeck_app_instance）。一行对应「一个服务在某台服务器上的某个端口」。
 * <p>
 * 实例的 JDK、启动命令与参数随实例保存，之后的启动、重启、回滚都沿用该实例自己的配置（PRD FR-09）。
 */
@Getter
@Setter
@TableName("opsdeck_service_instance")
public class AppInstance extends BaseEntity {

    /** 归属部门（冗余自服务器） */
    private Long departmentId;

    /** 归属环境（冗余自服务器） */
    private Long environmentId;

    private Long serviceId;
    private Long serverId;

    /** 当前版本 ID */
    private Long versionId;

    /** 使用的 JDK 路径 */
    private String jdkPath;

    private Integer port;

    /** 进程号 */
    private Integer pid;

    /** 实例状态 */
    private InstanceStatus instStatus;

    /** 实例的启动命令 */
    private String startCmd;
    private String jvmArgs;
    private String progArgs;

    /** 实例的环境变量，JSON 文本 */
    private String envJson;

    /** jar 所在目录，部署时按服务器配置拼出并固定，不随服务器配置变更（ADR-013） */
    private String installDir;

    /** 本次启动时间 */
    private LocalDateTime startTime;

    /** 进程占用内存 MB */
    private Integer pidMemMb;

    /** 来源：DEPLOY 部署 / ADOPT 纳管 */
    private SourceType sourceType;

    /** 实例状态。进程消失且不是平台操作导致 → ABNORMAL_EXIT（异常退出） */
    @Getter
    public enum InstanceStatus {
        /** 部署中 */
        DEPLOYING,
        /** 启动中 */
        STARTING,
        /** 运行中 */
        RUNNING,
        /** 停止中 */
        STOPPING,
        /** 已停止 */
        STOPPED,
        /** 部署失败 */
        DEPLOY_FAILED,
        /** 异常退出 */
        ABNORMAL_EXIT,
        /** 状态未知（例如服务器失联时） */
        UNKNOWN;

        @EnumValue
        @JsonValue
        private final String code = name();

        /** 进程应当存在的状态 */
        public boolean isProcessExpected() {
            return this == STARTING || this == RUNNING;
        }
    }

    /** 实例来源 */
    @Getter
    public enum SourceType {
        DEPLOY,
        ADOPT;

        @EnumValue
        @JsonValue
        private final String code = name();
    }
}
