package com.tang.wcg.opsdeck.system.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SysConfigRulesTest {

    @Test
    void intervalRange() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "60"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "5"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_INTERVAL_SEC, "3601"));
    }

    @Test
    void retainRange() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "7"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "0"));
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "90"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "6"));
    }

    @Test
    void boolType() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_ENABLED, "true"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_COLLECT_ENABLED, "yes"));
    }
}
