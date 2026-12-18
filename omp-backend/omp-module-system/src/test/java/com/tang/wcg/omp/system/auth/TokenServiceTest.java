package com.tang.wcg.omp.system.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private SetOperations<String, String> setOps;

    private TokenService service;

    @BeforeEach
    void setUp() {
        lenient().when(redis.opsForValue()).thenReturn(valueOps);
        lenient().when(redis.opsForSet()).thenReturn(setOps);
        service = new TokenService(redis);
        ReflectionTestUtils.setField(service, "longMinutes", 720L);
        ReflectionTestUtils.setField(service, "shortMinutes", 30L);
    }

    @Test
    void validate_long_token_renews_ttl() {
        when(valueOps.get("omp:token:long:abc")).thenReturn("7");

        assertEquals(7L, service.validateLong("abc"));
        verify(redis).expire("omp:token:long:abc", Duration.ofMinutes(720));
    }

    @Test
    void issue_and_validate_short_token_round_trip_and_renew() {
        UserPrincipal principal = new UserPrincipal(1L, "admin", "管理员", 1L, 1L, Set.of(1L),
                true, false, Set.of("ROLE_SUPER_ADMIN"));
        service.issueShort(principal);
        org.mockito.ArgumentCaptor<String> valueCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<String> keyCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(keyCaptor.capture(), valueCaptor.capture(), org.mockito.ArgumentMatchers.eq(Duration.ofMinutes(30)));
        String token = keyCaptor.getValue().substring("omp:token:short:".length());
        when(valueOps.get(keyCaptor.getValue())).thenReturn(valueCaptor.getValue());

        UserPrincipal loaded = service.validateShort(token);

        assertNotNull(loaded);
        assertEquals("admin", loaded.getUsername());
        verify(redis).expire(keyCaptor.getValue(), Duration.ofMinutes(30));
    }

    @Test
    void invalidate_user_deletes_all_short_tokens() {
        when(setOps.members("omp:token:short:user:admin")).thenReturn(Set.of("t1", "t2"));

        service.invalidateUser("admin");

        verify(redis).delete("omp:token:short:t1");
        verify(redis).delete("omp:token:short:t2");
        verify(redis).delete("omp:token:short:user:admin");
    }
}
