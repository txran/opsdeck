package com.tang.wcg.opsdeck.web.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.application.app.App;
import com.tang.wcg.opsdeck.application.app.AppMapper;
import com.tang.wcg.opsdeck.application.deploy.DeployTask;
import com.tang.wcg.opsdeck.application.deploy.DeployTaskMapper;
import com.tang.wcg.opsdeck.application.instance.AppInstance;
import com.tang.wcg.opsdeck.application.instance.AppInstanceMapper;
import com.tang.wcg.opsdeck.application.release.ReleaseRecord;
import com.tang.wcg.opsdeck.application.release.ReleaseRecordMapper;
import com.tang.wcg.opsdeck.application.version.AppVersion;
import com.tang.wcg.opsdeck.application.version.AppVersionMapper;
import com.tang.wcg.opsdeck.server.manage.Server;
import com.tang.wcg.opsdeck.server.manage.ServerMapper;
import com.tang.wcg.opsdeck.system.dept.DepartmentReferenceChecker;
import com.tang.wcg.opsdeck.system.env.EnvironmentReferenceChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 部门/环境删除前的业务引用检查。放在 web 层，避免 system 模块反向依赖 server/app。
 */
@Component
@RequiredArgsConstructor
public class BusinessReferenceChecker implements DepartmentReferenceChecker, EnvironmentReferenceChecker {

    private final ServerMapper serverMapper;
    private final AppMapper appMapper;
    private final AppVersionMapper versionMapper;
    private final AppInstanceMapper instanceMapper;
    private final DeployTaskMapper taskMapper;
    private final ReleaseRecordMapper releaseMapper;

    @Override
    public boolean hasDepartmentReferences(Long departmentId) {
        return countByDepartment(departmentId) > 0;
    }

    @Override
    public boolean hasEnvironmentReferences(Long environmentId) {
        return countByEnvironment(environmentId) > 0;
    }

    private long countByDepartment(Long departmentId) {
        long total = 0;
        total += count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .eq(Server::getDepartmentId, departmentId)));
        total += count(appMapper.selectCount(Wrappers.<App>lambdaQuery()
                .eq(App::getDepartmentId, departmentId)));
        total += count(versionMapper.selectCount(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getDepartmentId, departmentId)));
        total += count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getDepartmentId, departmentId)));
        total += count(taskMapper.selectCount(Wrappers.<DeployTask>lambdaQuery()
                .eq(DeployTask::getDepartmentId, departmentId)));
        total += count(releaseMapper.selectCount(Wrappers.<ReleaseRecord>lambdaQuery()
                .eq(ReleaseRecord::getDepartmentId, departmentId)));
        return total;
    }

    private long countByEnvironment(Long environmentId) {
        long total = 0;
        total += count(serverMapper.selectCount(Wrappers.<Server>lambdaQuery()
                .eq(Server::getEnvironmentId, environmentId)));
        total += count(appMapper.selectCount(Wrappers.<App>lambdaQuery()
                .eq(App::getEnvironmentId, environmentId)));
        total += count(versionMapper.selectCount(Wrappers.<AppVersion>lambdaQuery()
                .eq(AppVersion::getEnvironmentId, environmentId)));
        total += count(instanceMapper.selectCount(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getEnvironmentId, environmentId)));
        total += count(taskMapper.selectCount(Wrappers.<DeployTask>lambdaQuery()
                .eq(DeployTask::getEnvironmentId, environmentId)));
        total += count(releaseMapper.selectCount(Wrappers.<ReleaseRecord>lambdaQuery()
                .eq(ReleaseRecord::getEnvironmentId, environmentId)));
        return total;
    }

    private long count(Long value) {
        return value == null ? 0 : value;
    }
}