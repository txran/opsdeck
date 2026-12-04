package com.tang.wcg.omp.server.agent;

import java.util.List;

/**
 * 进程监控挂接点。
 * <p>
 * 实例属于服务模块（omp-application），服务器模块不能反向依赖它，所以这里定义扩展点：
 * 服务模块提供一个实现，Agent 心跳时由服务器模块调用，得到「要监控谁」以及「上报结果交给谁」。
 * 没有实现时（例如只做服务器管理）监控清单为空，不影响其他功能。
 */
public interface ProcessMonitorHook {

    /** 该服务器上需要监控的进程 */
    List<MonitorProc> monitorTargets(Long serverId);

    /** 应用 Agent 上报的存活结果 */
    void applyProcReports(Long serverId, List<AgentProcReport> reports);
}
