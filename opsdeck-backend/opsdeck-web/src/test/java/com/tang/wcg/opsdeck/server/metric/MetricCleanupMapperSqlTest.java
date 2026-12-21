package com.tang.wcg.opsdeck.server.metric;

import org.apache.ibatis.annotations.Delete;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指标保留期到了要物理删除。MyBatis-Plus 的 delete 会走 @TableLogic 变成
 * UPDATE deleted=id，行永远留在表里；这两条清理必须用显式 DELETE ... LIMIT。
 */
class MetricCleanupMapperSqlTest {

    @Test
    void rawCleanupUsesPhysicalDeleteWithLimit() throws Exception {
        String sql = String.join(" ", ServerMetricMapper.class
                .getMethod("deleteBefore", LocalDateTime.class, int.class)
                .getAnnotation(Delete.class).value()).toUpperCase();
        assertTrue(sql.startsWith("DELETE FROM"), sql);
        assertTrue(sql.contains("LIMIT"), sql);
    }

    @Test
    void hourlyCleanupUsesPhysicalDeleteWithLimit() throws Exception {
        String sql = String.join(" ", ServerMetricHourlyMapper.class
                .getMethod("deleteBefore", LocalDateTime.class, int.class)
                .getAnnotation(Delete.class).value()).toUpperCase();
        assertTrue(sql.startsWith("DELETE FROM"), sql);
        assertTrue(sql.contains("LIMIT"), sql);
    }
}
