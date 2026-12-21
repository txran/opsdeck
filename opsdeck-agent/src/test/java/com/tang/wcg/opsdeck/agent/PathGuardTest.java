package com.tang.wcg.opsdeck.agent;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathGuardTest {

    @Test
    void acceptsPathUnderConfiguredRoot() {
        assertTrue(PathGuard.allowed("/opt/opsdeck-agent/work/app.jar", List.of("/opt/opsdeck-agent")));
        assertTrue(PathGuard.allowed("/opt/opsdeck-agent", List.of("/opt/opsdeck-agent")));
    }

    @Test
    void rejectsPathOutsideConfiguredRoot() {
        assertFalse(PathGuard.allowed("/etc/passwd", List.of("/opt/opsdeck-agent")));
        assertFalse(PathGuard.allowed("/opt/opsdeck-agent-other/x", List.of("/opt/opsdeck-agent")));
    }

    @Test
    void rejectsTraversalAndEmptyPath() {
        assertFalse(PathGuard.allowed("/opt/opsdeck-agent/../etc/passwd", List.of("/opt/opsdeck-agent")));
        assertFalse(PathGuard.allowed(null, List.of("/opt/opsdeck-agent")));
        assertFalse(PathGuard.allowed("", List.of("/opt/opsdeck-agent")));
    }

    @Test
    void emptyRootsMeansAnySafeAbsolutePath() {
        assertTrue(PathGuard.allowed("/tmp/a.jar", List.of()));
        assertFalse(PathGuard.allowed("relative/a.jar", List.of()));
    }
}
