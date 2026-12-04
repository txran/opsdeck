package com.tang.wcg.omp.server.agent;

/**
 * 下发并要求 Agent 监控的进程。
 *
 * @param instanceId 实例 ID，回传存活结果时带回
 * @param installDir 安装目录，用于核对进程命令行，避免进程号被复用后误判
 * @param pid        平台记录的进程号，仅作参考，Agent 以 pid 文件与命令行核对为准
 */
public record MonitorProc(Long instanceId, String installDir, Integer pid) {
}
