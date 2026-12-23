package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;

/**
 * 运行节点的服务端口池规则：部署新实例时只在这个闭区间内分配端口。
 */
public final class ServerPortPool {

    public static final int DEFAULT_START = 20000;
    public static final int DEFAULT_END = 29999;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;

    private ServerPortPool() {
    }

    public static void validate(Integer start, Integer end) {
        if (start == null || end == null) {
            throw BizException.paramError("服务端口池起始端口和结束端口不能为空");
        }
        if (start < MIN_PORT || end > MAX_PORT || start > end) {
            throw BizException.paramError("服务端口池必须在 1024 到 65535 之间，且起始端口不能大于结束端口");
        }
    }

    public static boolean contains(Integer start, Integer end, int port) {
        return start != null && end != null && start >= MIN_PORT && end <= MAX_PORT
                && start <= end && port >= start && port <= end;
    }
}
