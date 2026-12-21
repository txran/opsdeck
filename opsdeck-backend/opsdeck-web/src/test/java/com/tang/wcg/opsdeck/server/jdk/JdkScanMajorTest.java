package com.tang.wcg.opsdeck.server.jdk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdkScanMajorTest {

    @Test
    void majorVersions() {
        assertEquals(8, JdkScanService.majorOf("1.8.0_392"));
        assertEquals(11, JdkScanService.majorOf("11.0.20"));
        assertEquals(17, JdkScanService.majorOf("17.0.11"));
        assertEquals(21, JdkScanService.majorOf("21.0.11"));
        assertEquals(0, JdkScanService.majorOf("unknown"));
    }

    @Test
    void javaHomeStripsExecutable() {
        assertEquals("/opt/jdk17",
                com.tang.wcg.opsdeck.application.instance.ScriptRenderer.javaHome("/opt/jdk17/bin/java"));
        assertEquals("/opt/jdk8",
                com.tang.wcg.opsdeck.application.instance.ScriptRenderer.javaHome("/opt/jdk8/jre/bin/java"));
    }

    @Test
    void jdkViewShape() {
        var view = new JdkScanService.JdkView(8, "/opt/jdk8", true, true);
        assertEquals(8, view.major());
        assertTrue(view.configured());
        assertTrue(view.isDefault());
    }
}
