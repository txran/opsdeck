package com.tang.wcg.omp.application.app;

import lombok.Data;

/**
 * 服务分页查询参数。
 */
@Data
public class AppQuery {

    private int pageNum = 1;
    private int pageSize = 20;

    /** 名称或编码的模糊匹配 */
    private String keyword;

    private String groupName;

    public long safePageNum() {
        return Math.max(1, pageNum);
    }

    public long safePageSize() {
        return Math.min(200, Math.max(1, pageSize));
    }
}
