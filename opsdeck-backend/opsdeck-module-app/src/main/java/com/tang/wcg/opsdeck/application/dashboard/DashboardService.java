package com.tang.wcg.opsdeck.application.dashboard;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.deploy.DeployQuery;
import com.tang.wcg.opsdeck.application.deploy.DeployService;
import com.tang.wcg.opsdeck.application.deploy.DeployTask;
import com.tang.wcg.opsdeck.application.deploy.DeployTaskMapper;
import com.tang.wcg.opsdeck.application.deploy.DeployTaskVO;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstanceVO;
import com.tang.wcg.opsdeck.application.instance.InstanceQuery;
import com.tang.wcg.opsdeck.application.instance.InstanceService;
import com.tang.wcg.opsdeck.server.manage.OnlineStatus;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 看板（技术设计 8.4 GET /api/dashboard/summary）。
 * <p>
 * 一期不做告警，异常情况在页面上标红展示，靠人看。统计口径直接查库，规模小不需要缓存。
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final ServerMapper serverMapper;
    private final AppMapper appMapper;
    private final AppInstanceMapper instanceMapper;
    private final DeployTaskMapper taskMapper;
    private final InstanceService instanceService;
    private final DeployService deployService;
    private final DataScopeService dataScopeService;

    public DashboardSummary summary() {
        DataScope scope = dataScopeService.current();
        long serverTotal = count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())));
        long serverOnline = count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .eq(Server::getOnlineStatus, OnlineStatus.ONLINE)));
        long serverOffline = count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .eq(Server::getOnlineStatus, OnlineStatus.OFFLINE)));
        long serverLost = count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .in(Server::getDepartmentId, scope.departmentIds())
                .eq(Server::getEnvironmentId, scope.environmentId())
                .eq(Server::getOnlineStatus, OnlineStatus.LOST)));

        long serviceTotal = count(appMapper.selectCount(Wrappers.<App>lambdaQuery()
                .in(App::getDepartmentId, scope.departmentIds())
                .eq(App::getEnvironmentId, scope.environmentId())));
        long instanceTotal = count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())));
        long instanceRunning = count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getInstStatus, AppInstance.InstanceStatus.RUNNING)));
        long instanceStopped = count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getInstStatus, AppInstance.InstanceStatus.STOPPED)));
        long instanceAbnormal = count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getInstStatus, AppInstance.InstanceStatus.ABNORMAL_EXIT)));
        long instanceDeploying = count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getDepartmentId, scope.departmentIds())
                .eq(AppInstance::getEnvironmentId, scope.environmentId())
                .eq(AppInstance::getInstStatus, AppInstance.InstanceStatus.DEPLOYING)));
        long deployRunning = count(taskMapper.selectCount(Wrappers.<DeployTask>lambdaQuery()
                .in(DeployTask::getDepartmentId, scope.departmentIds())
                .eq(DeployTask::getEnvironmentId, scope.environmentId())
                .eq(DeployTask::getTaskStatus, DeployTask.TaskStatus.RUNNING)));

        DeployQuery deployQuery = new DeployQuery();
        deployQuery.setPageSize(5);
        List<DeployTaskVO> recentDeploys = deployService.page(deployQuery).getList();

        InstanceQuery abnormalQuery = new InstanceQuery();
        abnormalQuery.setStatus(AppInstance.InstanceStatus.ABNORMAL_EXIT);
        abnormalQuery.setPageSize(10);
        List<AppInstanceVO> abnormalInstances = instanceService.page(abnormalQuery).getList();

        return new DashboardSummary(serverTotal, serverOnline, serverOffline, serverLost, serviceTotal,
                instanceTotal, instanceRunning, instanceStopped, instanceAbnormal, instanceDeploying,
                deployRunning, recentDeploys, abnormalInstances);
    }

    private static long count(Long value) {
        return value == null ? 0 : value;
    }

    /** 看板数据 */
    public record DashboardSummary(
            long serverTotal, long serverOnline, long serverOffline, long serverLost,
            long serviceTotal,
            long instanceTotal, long instanceRunning, long instanceStopped, long instanceAbnormal,
            long instanceDeploying,
            long deployRunning,
            List<DeployTaskVO> recentDeploys,
            List<AppInstanceVO> abnormalInstances
    ) {
    }
}
