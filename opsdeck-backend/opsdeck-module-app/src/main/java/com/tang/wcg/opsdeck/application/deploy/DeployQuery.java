package com.tang.wcg.opsdeck.application.deploy;

import lombok.Data;

/**
 * 部署任务列表查询参数。
 */
@Data
public class DeployQuery {

    private int pageNum = 1;
    private int pageSize = 20;

    private Long serviceId;
    private DeployTask.TaskStatus status;

    public long safePageNum() {
        return Math.max(1, pageNum);
    }

    public long safePageSize() {
        return Math.min(100, Math.max(1, pageSize));
    }
}
