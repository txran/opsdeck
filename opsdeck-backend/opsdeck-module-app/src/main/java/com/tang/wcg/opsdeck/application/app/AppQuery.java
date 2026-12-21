package com.tang.wcg.opsdeck.application.app;

import lombok.Data;

/**
 * 服务分页查询参数（技术设计 8.4：serviceCode、serviceName）。
 */
@Data
public class AppQuery {

    private int pageNum = 1;
    private int pageSize = 20;

    /** 编码精确匹配 */
    private String serviceCode;

    /** 名称模糊匹配 */
    private String serviceName;

    public long safePageNum() {
        return Math.max(1, pageNum);
    }

    public long safePageSize() {
        return Math.min(200, Math.max(1, pageSize));
    }
}
