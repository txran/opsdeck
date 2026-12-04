package com.tang.wcg.omp.server.agent;

/**
 * Agent 回传的任务结果。
 *
 * @param status   SUCCESS 或 FAIL
 * @param result   结果内容；约定为 JSON：{"exitStatus":0,"stdout":"...","stderr":"..."}
 * @param errorMsg 失败原因（status=FAIL 时有意义）
 */
public record AgentTaskResultRequest(String status, String result, String errorMsg) {
}
