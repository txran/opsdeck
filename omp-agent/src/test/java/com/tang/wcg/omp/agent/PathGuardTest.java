package com.tang.wcg.omp.agent;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathGuardTest {

    @Test
    void acceptsPathUnderConfiguredRoot() {
        assertTrue(PathGuard.allowed("/opt/omp-agent/work/app.jar", List.of("/opt/omp-agent")));
        assertTrue(PathGuard.allowed("/opt/omp-agent", List.of("/opt/omp-agent")));
    }

    @Test
    void rejectsPathOutsideConfiguredRoot() {
        assertFalse(PathGuard.allowed("/etc/passwd", List.of("/opt/omp-agent")));
        assertFalse(PathGuard.allowed("/opt/omp-agent-other/x", List.of("/opt/omp-agent")));
    }

    @Test
    void rejectsTraversalAndEmptyPath() {
        assertFalse(PathGuard.allowed("/opt/omp-agent/../etc/passwd", List.of("/opt/omp-agent")));
        assertFalse(PathGuard.allowed(null, List.of("/opt/omp-agent")));
        assertFalse(PathGuard.allowed("", List.of("/opt/omp-agent")));
    }

    @Test
    void emptyRootsMeansAnySafeAbsolutePath() {
        assertTrue(PathGuard.allowed("/tmp/a.jar", List.of()));
        assertFalse(PathGuard.allowed("relative/a.jar", List.of()));
    }
}
