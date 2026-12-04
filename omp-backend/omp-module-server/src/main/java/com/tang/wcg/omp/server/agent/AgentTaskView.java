package com.tang.wcg.omp.server.agent;

/**
 * 下发给 Agent 的任务。只包含白名单任务的参数，不含任意命令（ADR-003）。
 *
 * @param taskId  任务 ID，回传结果时使用
 * @param type    任务类型，对应 {@link com.tang.wcg.omp.server.agent.AgentTask.AgentTaskType}
 * @param payload 任务参数，JSON 文本
 */
public record AgentTaskView(Long taskId, String type, String payload) {
}
