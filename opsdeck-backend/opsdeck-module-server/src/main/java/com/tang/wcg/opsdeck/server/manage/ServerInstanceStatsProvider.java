package com.tang.wcg.opsdeck.server.manage;

import java.util.List;
import java.util.Map;

/**
 * 服务器列表的实例数统计扩展点。
 * <p>
 * 实例属于服务模块（opsdeck-module-app），服务器模块不能反向依赖它；由服务模块实现后，
 * 服务器列表页就能显示「运行中 / 总数」而不必让服务器模块去查实例表。
 */
public interface ServerInstanceStatsProvider {

    ServerInstanceStats stats(Long serverId);

    Map<Long, ServerInstanceStats> statsOf(List<Long> serverIds);

    record ServerInstanceStats(long total, long running) {
    }
}
