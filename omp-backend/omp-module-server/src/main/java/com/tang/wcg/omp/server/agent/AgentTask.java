package com.tang.wcg.omp.server.agent;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonValue;
import com.tang.wcg.omp.common.mybatis.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 待 Agent 领取的任务（表 omp_agent_task）。平台写入，Agent 长轮询领取并回传结果。
 */
@Getter
@Setter
@TableName("omp_agent_task")
public class AgentTask extends BaseEntity {

    private Long serverId;

    /** {@link AgentTaskType} */
    private AgentTaskType taskType;

    /** 任务参数，JSON 文本。只包含白名单任务的参数，不含任意命令 */
    private String payloadJson;

    /** {@link AgentTaskStatus} */
    private AgentTaskStatus taskStatus;

    /** 执行结果 */
    private String resultText;

    private Integer retryCount;

    /** 过期时间，过期未领取则作废 */
    private LocalDateTime expireTime;

    private LocalDateTime finishTime;

    /** 任务类型白名单。Agent 只实现这些类型，其他类型一律拒绝（技术设计第十章）。 */
    @Getter
    public enum AgentTaskType {
        /** 检查进程存活 */
        PROC_CHECK,
        /** 停止进程 */
        PROC_STOP,
        /** 启动进程 */
        PROC_START,
        /** 下载文件 */
        FILE_DOWNLOAD,
        /** JDK 扫描 */
        JDK_SCAN,
        /** 查看日志尾部 */
        LOG_TAIL,
        /** 端口检查 */
        PORT_CHECK,
        /** 创建目录并测试可写（部署预检用，与 SSH 通道的 DirWriteTest 对应） */
        DIR_TEST,
        /** 查询路径所在文件系统的剩余空间（部署预检用） */
        DISK_FREE,
        /** 写入文本文件（启动脚本、环境变量脚本） */
        FILE_WRITE,
        /** 复制或移动文件（备份、恢复与替换 app.jar） */
        FILE_COPY,
        /** 计算文件 MD5（传输后校验） */
        FILE_MD5;

        @EnumValue
        @JsonValue
        private final String code = name();
    }

    /** 任务状态 */
    @Getter
    public enum AgentTaskStatus {
        /** 待领取 */
        PENDING,
        /** 已被领取 */
        DISPATCHED,
        /** 执行中 */
        RUNNING,
        /** 成功 */
        SUCCESS,
        /** 失败 */
        FAIL,
        /** 过期作废 */
        EXPIRED;

        @EnumValue
        @JsonValue
        private final String code = name();
    }
}
