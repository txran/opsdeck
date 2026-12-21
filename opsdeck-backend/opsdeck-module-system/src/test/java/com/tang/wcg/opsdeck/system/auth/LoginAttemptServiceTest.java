package com.tang.wcg.opsdeck.system.auth;

import com.tang.wcg.opsdeck.common.util.RedisUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {

    @Mock
    private RedisUtil redis;

    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        service = new LoginAttemptService(redis);
        ReflectionTestUtils.setField(service, "maxFailures", 5L);
        ReflectionTestUtils.setField(service, "lockMinutes", 15L);
    }

    @Test
    void username_is_normalized_to_lowercase_in_key() {
        when(redis.get("opsdeck:auth:fail:admin:127.0.0.1")).thenReturn("5");

        service.isLocked("Admin", "127.0.0.1");

        verify(redis).get("opsdeck:auth:fail:admin:127.0.0.1");
    }

    @Test
    void every_failure_refreshes_lock_ttl() {
        when(redis.increment("opsdeck:auth:fail:admin:127.0.0.1")).thenReturn(2L);

        service.onFailure("ADMIN", "127.0.0.1");

        verify(redis).expire("opsdeck:auth:fail:admin:127.0.0.1", Duration.ofMinutes(15));
    }

    @Test
    void disabled_account_failure_still_counts() {
        when(redis.get("opsdeck:auth:fail:user:10.0.0.1")).thenReturn("4");

        assertFalse(service.isLocked("user", "10.0.0.1"));
    }
}
