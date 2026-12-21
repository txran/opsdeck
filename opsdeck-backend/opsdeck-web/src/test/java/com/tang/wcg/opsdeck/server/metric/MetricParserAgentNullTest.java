package com.tang.wcg.opsdeck.server.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Agent 指标缺字段时必须留 null，不能当成 0 写库——
 * 0% CPU 和「没采到」在曲线上是两回事。
 */
class MetricParserAgentNullTest {

    @Test
    void missingOrNonNumericFieldsStayNull() throws Exception {
        MetricSample sample = MetricParser.parseAgent(new ObjectMapper().readTree("""
                {
                  "cpuUsage": null,
                  "memUsage": "not-a-number",
                  "memTotalMb": null,
                  "diskUsage": 30.5
                }
                """));

        assertNull(sample.cpuUsage());
        assertNull(sample.memUsage());
        assertNull(sample.memTotalMb());
        assertNull(sample.memUsedMb());
        assertNull(sample.diskUsedMb());
        assertNull(sample.load1m());
        assertNull(sample.netInKb());
    }
}