package com.tang.wcg.opsdeck.server.manage;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 服务器列表查询（PRD FR-03）：按名称或 IP 搜索，按类型、接入方式、状态筛选。
 */
@Data
public class ServerPageQuery {

    @NotNull(message = "页码不能为空")
    @Min(value = 1, message = "页码从 1 开始")
    private Integer pageNum = 1;

    @NotNull(message = "每页条数不能为空")
    @Min(value = 1, message = "每页至少 1 条")
    @Max(value = 200, message = "每页最多 200 条")
    private Integer pageSize = 10;

    /** 名称或 IP 关键字 */
    private String keyword;

    private ServerType serverType;
    private AccessType accessType;
    private OnlineStatus onlineStatus;
}
