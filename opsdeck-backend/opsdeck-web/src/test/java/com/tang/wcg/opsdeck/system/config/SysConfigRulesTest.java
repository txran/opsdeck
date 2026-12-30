package com.tang.wcg.opsdeck.system.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SysConfigRulesTest {

    @Test
    void retainRange() {
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "7"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_RAW_RETAIN_DAYS, "0"));
        assertNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "90"));
        assertNotNull(SysConfigRules.validate(SysConfigKeys.METRIC_AGG_RETAIN_DAYS, "6"));
    }
}
