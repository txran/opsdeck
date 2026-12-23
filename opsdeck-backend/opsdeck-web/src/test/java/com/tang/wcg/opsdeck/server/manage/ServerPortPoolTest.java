package com.tang.wcg.opsdeck.server.manage;

import com.tang.wcg.opsdeck.common.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerPortPoolTest {

    @Test
    void acceptsValidRange() {
        assertDoesNotThrow(() -> ServerPortPool.validate(20000, 29999));
        assertTrue(ServerPortPool.contains(20000, 29999, 20000));
        assertTrue(ServerPortPool.contains(20000, 29999, 29999));
        assertFalse(ServerPortPool.contains(20000, 29999, 19999));
    }

    @Test
    void rejectsMissingOrInvalidRange() {
        assertThrows(BizException.class, () -> ServerPortPool.validate(null, 29999));
        assertThrows(BizException.class, () -> ServerPortPool.validate(20000, null));
        assertThrows(BizException.class, () -> ServerPortPool.validate(1023, 20000));
        assertThrows(BizException.class, () -> ServerPortPool.validate(20000, 65536));
        assertThrows(BizException.class, () -> ServerPortPool.validate(30000, 20000));
    }

    @Test
    void containsReturnsFalseForMissingRange() {
        assertFalse(ServerPortPool.contains(null, null, 20000));
    }
}
