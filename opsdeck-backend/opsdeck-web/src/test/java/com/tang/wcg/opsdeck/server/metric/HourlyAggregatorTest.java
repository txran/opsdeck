package com.tang.wcg.opsdeck.server.metric;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class HourlyAggregatorTest {

    private static MetricSample sample(long memTotal, long memUsed, String cpu, String disk) {
        return new MetricSample(new BigDecimal(cpu), new BigDecimal("40"), memTotal, memUsed,
                new BigDecimal(disk), 1000L, 500L, "[]", null, null, null, null, null);
    }

    @Test
    void totalsUseLastSample() {
        var hour = LocalDateTime.of(2026, 12, 4, 15, 0);
        var rows = List.of(sample(8192, 4096, "10", "20"), sample(16384, 8192, "30", "40"));
        ServerMetricHourly h = HourlyAggregator.aggregate(1L, hour, rows);
        assertNotNull(h);
        assertEquals(16384L, h.getMemTotalMb());
        assertEquals(0, new BigDecimal("6144.00").compareTo(h.getMemUsedAvg()));
        assertEquals(0, new BigDecimal("8192").compareTo(new BigDecimal(h.getMemUsedMax().toPlainString())));
        assertEquals(2, h.getSampleCount());
    }

    @Test
    void emptySamplesReturnNull() {
        assertNull(HourlyAggregator.aggregate(1L, LocalDateTime.now(), List.of()));
    }
}
