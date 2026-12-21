package com.tang.wcg.opsdeck.application.release;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tang.wcg.opsdeck.common.result.PageResult;
import com.tang.wcg.opsdeck.system.scope.DataScope;
import com.tang.wcg.opsdeck.system.scope.DataScopeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 发布记录（PRD FR-14）。部署、回滚、纳管、启停各写一条，页面按服务查看。
 * <p>
 * 一期不做操作审计，本表只记录与服务发布相关的事实；操作人字段留待二期接入登录后填充。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReleaseRecordService {

    private final ReleaseRecordMapper releaseMapper;
    private final DataScopeService dataScopeService;

    public void record(Long departmentId, Long environmentId,
                       Long serviceId, Long instanceId, Long versionId,
                       ReleaseRecord.ActionType action, boolean success, String failReason) {
        ReleaseRecord record = new ReleaseRecord();
        record.setDepartmentId(departmentId);
        record.setEnvironmentId(environmentId);
        record.setServiceId(serviceId);
        record.setInstanceId(instanceId);
        record.setVersionId(versionId);
        record.setActionType(action);
        record.setResult(success ? "SUCCESS" : "FAIL");
        record.setFailReason(success ? null : truncate(failReason));
        releaseMapper.insert(record);
    }

    public List<ReleaseRecord> listByService(Long serviceId, int limit) {
        DataScope scope = dataScopeService.current();
        return releaseMapper.selectList(Wrappers.<ReleaseRecord>lambdaQuery()
                .in(ReleaseRecord::getDepartmentId, scope.departmentIds())
                .eq(ReleaseRecord::getEnvironmentId, scope.environmentId())
                .eq(ReleaseRecord::getServiceId, serviceId)
                .orderByDesc(ReleaseRecord::getId)
                .last("LIMIT " + Math.min(500, Math.max(1, limit))));
    }

    /** 服务维度的发布记录分页（技术设计 8.4） */
    public PageResult<ReleaseRecord> page(Long serviceId, int pageNum, int pageSize) {
        DataScope scope = dataScopeService.current();
        Page<ReleaseRecord> page = releaseMapper.selectPage(
                Page.of(Math.max(1, pageNum), Math.min(200, Math.max(1, pageSize))),
                Wrappers.<ReleaseRecord>lambdaQuery()
                        .in(ReleaseRecord::getDepartmentId, scope.departmentIds())
                        .eq(ReleaseRecord::getEnvironmentId, scope.environmentId())
                        .eq(ReleaseRecord::getServiceId, serviceId)
                        .orderByDesc(ReleaseRecord::getId));
        return PageResult.of(page, page.getRecords());
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
