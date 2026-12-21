package com.tang.wcg.opsdeck.common.exception;

import org.slf4j.MDC;

/**
 * 追踪号工具。追踪号由 TraceIdFilter 在每个请求开始时生成并放入日志上下文。
 */
public final class TraceIds {

    public static final String MDC_KEY = "traceId";

    public static final String HEADER = "X-Trace-Id";

    private TraceIds() {
    }

    public static String current() {
        return MDC.get(MDC_KEY);
    }
}
