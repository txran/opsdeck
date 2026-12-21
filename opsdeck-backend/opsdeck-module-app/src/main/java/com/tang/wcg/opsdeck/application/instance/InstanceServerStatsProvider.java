package com.tang.wcg.opsdeck.application.instance;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.tang.wcg.opsdeck.server.manage.ServerInstanceStatsProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务器列表的实例数统计（服务模块实现，服务器模块调用，避免反向依赖）。
 */
@Component
@RequiredArgsConstructor
public class InstanceServerStatsProvider implements ServerInstanceStatsProvider {

    private final AppInstanceMapper instanceMapper;

    @Override
    public ServerInstanceStats stats(Long serverId) {
        List<AppInstance> rows = instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                .eq(AppInstance::getServerId, serverId));
        return count(rows);
    }

    @Override
    public Map<Long, ServerInstanceStats> statsOf(List<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        List<AppInstance> rows = instanceMapper.selectList(Wrappers.<AppInstance>lambdaQuery()
                .in(AppInstance::getServerId, serverIds));
        Map<Long, long[]> counts = new HashMap<>();
        for (AppInstance row : rows) {
            long[] pair = counts.computeIfAbsent(row.getServerId(), id -> new long[2]);
            pair[0]++;
            if (row.getInstStatus() == AppInstance.InstanceStatus.RUNNING) {
                pair[1]++;
            }
        }
        Map<Long, ServerInstanceStats> result = new HashMap<>();
        counts.forEach((serverId, pair) -> result.put(serverId,
                new ServerInstanceStats(pair[0], pair[1])));
        return result;
    }

    private static ServerInstanceStats count(List<AppInstance> rows) {
        long running = rows.stream()
                .filter(row -> row.getInstStatus() == AppInstance.InstanceStatus.RUNNING)
                .count();
        return new ServerInstanceStats(rows.size(), running);
    }
}
