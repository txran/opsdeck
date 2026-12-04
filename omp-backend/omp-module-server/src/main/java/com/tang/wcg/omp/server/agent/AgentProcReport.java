package com.tang.wcg.omp.server.agent;

/**
 * 单个被监控进程的存活结果。
 *
 * @param instanceId 实例 ID
 * @param alive      进程是否存活
 * @param pid        实际读到的进程号，可能与平台记录的不一致
 */
public record AgentProcReport(Long instanceId, boolean alive, Integer pid) {
}
