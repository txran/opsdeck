package com.tang.wcg.omp.system.auth;

import com.tang.wcg.omp.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PreAuthTokenServiceTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    @Test
    void consume_uses_atomic_get_and_delete() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.getAndDelete("omp:auth:pre:abc")).thenReturn("7");
        PreAuthTokenService service = new PreAuthTokenService(redis);

        assertEquals(7L, service.consume("abc"));
        verify(valueOps).getAndDelete("omp:auth:pre:abc");
    }

    @Test
    void consume_rejects_missing_token() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.getAndDelete("omp:auth:pre:gone")).thenReturn(null);
        PreAuthTokenService service = new PreAuthTokenService(redis);

        assertThrows(BizException.class, () -> service.consume("gone"));
    }
}
