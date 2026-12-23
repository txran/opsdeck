package com.tang.wcg.opsdeck.application.deploy;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

/**
 * 单台服务器的端口分配结果。port 与 error 二选一：分配成功时 error 为空。
 */
public record PortAllocationItem(
        @JsonSerialize(using = ToStringSerializer.class) Long serverId,
        String serverName,
        Integer port,
        String error
) {
}
