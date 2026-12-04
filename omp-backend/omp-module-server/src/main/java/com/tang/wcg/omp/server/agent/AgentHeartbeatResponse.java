package com.tang.wcg.omp.server.agent;

import java.util.List;

/**
 * 心跳响应。平台在这里下发「需要监控的进程清单」，Agent 在下一轮心跳中带回存活结果。
 *
 * @param monitorProcs 需要监控的进程
 * @param heartbeatIntervalSec 心跳间隔，允许平台调整
 * @param pollHangSec  长轮询挂起时长
 */
public record AgentHeartbeatResponse(
        List<MonitorProc> monitorProcs,
        int heartbeatIntervalSec,
        int pollHangSec
) {
}
