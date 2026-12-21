package com.tang.wcg.opsdeck.application.version;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VersionFileNameTest {

    @Test
    void pathRule() {
        assertEquals("order/order-1.2.0-2.jar", VersionFileName.relPath("order", "1.2.0", 2));
    }

    @Test
    void rejectsUnsafeSegments() {
        assertThrows(IllegalArgumentException.class, () -> VersionFileName.relPath("../x", "1.0.0", 1));
        assertThrows(IllegalArgumentException.class, () -> VersionFileName.relPath("order", "../1.0", 1));
        assertThrows(IllegalArgumentException.class, () -> VersionFileName.relPath("order", "1.0.0", 0));
    }
}
