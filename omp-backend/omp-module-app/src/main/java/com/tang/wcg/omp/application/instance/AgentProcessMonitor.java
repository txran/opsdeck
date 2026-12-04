package com.tang.wcg.omp.application.instance;

import com.tang.wcg.omp.server.agent.AgentProcReport;
import com.tang.wcg.omp.server.agent.MonitorProc;
import com.tang.wcg.omp.server.agent.ProcessMonitorHook;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 把 Agent 心跳里的进程存活结果接到实例状态上（技术设计 7.7）。
 * <p>
 * 服务器模块不依赖服务模块，所以这里用一个实现类挂上去：心跳时平台下发待监控清单，
 * Agent 下一轮心跳带回结果，由本类转换成实例状态。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentProcessMonitor implements ProcessMonitorHook {

    private final AppInstanceMapper instanceMapper;
    private final InstanceService instanceService;

    @Override
    public List<MonitorProc> monitorTargets(Long serverId) {
        return instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                        .eq(AppInstance::getServerId, serverId)
                        .in(AppInstance::getInstStatus,
                                AppInstance.InstanceStatus.RUNNING,
                                AppInstance.InstanceStatus.STARTING))
                .stream()
                .map(i -> new MonitorProc(i.getId(), i.getInstallDir(), i.getPid()))
                .toList();
    }

    @Override
    public void applyProcReports(Long serverId, List<AgentProcReport> reports) {
        for (AgentProcReport report : reports) {
            AppInstance instance = instanceMapper.selectById(report.instanceId());
            if (instance == null || !serverId.equals(instance.getServerId())) {
                continue;
            }
            if (report.alive()) {
                if (instance.getInstStatus() == AppInstance.InstanceStatus.STARTING) {
                    instanceService.markRunning(instance.getId(), report.pid());
                }
            } else if (instance.getInstStatus() == AppInstance.InstanceStatus.RUNNING
                    || instance.getInstStatus() == AppInstance.InstanceStatus.STARTING) {
                instanceService.markAbnormalExit(instance, "Agent 上报进程已不存在");
            }
        }
    }
}
