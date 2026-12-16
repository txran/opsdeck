package com.tang.wcg.omp.system.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        lenient().when(redis.opsForValue()).thenReturn(valueOps);
        service = new LoginAttemptService(redis);
        ReflectionTestUtils.setField(service, "maxFailures", 5L);
        ReflectionTestUtils.setField(service, "lockMinutes", 15L);
    }

    @Test
    void username_is_normalized_to_lowercase_in_key() {
        when(valueOps.get("omp:auth:fail:admin:127.0.0.1")).thenReturn("5");

        service.isLocked("Admin", "127.0.0.1");

        verify(valueOps).get("omp:auth:fail:admin:127.0.0.1");
    }

    @Test
    void every_failure_refreshes_lock_ttl() {
        when(valueOps.increment("omp:auth:fail:admin:127.0.0.1")).thenReturn(2L);

        service.onFailure("ADMIN", "127.0.0.1");

        verify(redis).expire("omp:auth:fail:admin:127.0.0.1", Duration.ofMinutes(15));
    }

    @Test
    void disabled_account_failure_still_counts() {
        when(valueOps.get("omp:auth:fail:user:10.0.0.1")).thenReturn("4");

        org.junit.jupiter.api.Assertions.assertFalse(service.isLocked("user", "10.0.0.1"));
    }
}
