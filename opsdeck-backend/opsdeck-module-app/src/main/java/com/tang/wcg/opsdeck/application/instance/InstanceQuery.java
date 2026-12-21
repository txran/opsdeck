package com.tang.wcg.opsdeck.application.instance;

import lombok.Data;

/**
 * 实例分页查询参数。
 */
@Data
public class InstanceQuery {

    private int pageNum = 1;
    private int pageSize = 20;

    private Long serviceId;
    private Long serverId;

    /** 实例状态，取值同 {@link AppInstance.InstanceStatus} */
    private AppInstance.InstanceStatus status;

    /** 按服务编码、服务名、服务器名模糊匹配 */
    private String keyword;

    public long safePageNum() {
        return Math.max(1, pageNum);
    }

    public long safePageSize() {
        return Math.min(200, Math.max(1, pageSize));
    }
}
