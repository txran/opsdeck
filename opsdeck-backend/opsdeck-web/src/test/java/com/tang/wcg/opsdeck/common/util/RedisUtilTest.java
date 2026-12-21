package com.tang.wcg.opsdeck.common.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisUtilTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private SetOperations<String, String> setOps;

    private RedisUtil util;

    @BeforeEach
    void setUp() {
        lenient().when(redis.opsForValue()).thenReturn(valueOps);
        lenient().when(redis.opsForSet()).thenReturn(setOps);
        util = new RedisUtil(redis);
    }

    @Test
    void set_with_ttl_delegates_to_value_operations() {
        util.set("k", "v", Duration.ofMinutes(5));

        verify(valueOps).set("k", "v", Duration.ofMinutes(5));
    }

    @Test
    void set_if_absent_returns_exactly_redis_result() {
        when(valueOps.setIfAbsent("k", "1", Duration.ofSeconds(30))).thenReturn(true, false);

        assertTrue(util.setIfAbsent("k", "1", Duration.ofSeconds(30)));
        assertFalse(util.setIfAbsent("k", "1", Duration.ofSeconds(30)));
    }

    @Test
    void get_expire_increment_and_delete_delegate() {
        when(valueOps.get("k")).thenReturn("v");
        when(valueOps.increment("n")).thenReturn(3L);
        when(redis.expire("k", Duration.ofSeconds(10))).thenReturn(true);
        when(redis.delete("k")).thenReturn(true);

        assertEquals("v", util.get("k"));
        assertEquals(3L, util.increment("n"));
        assertTrue(util.expire("k", Duration.ofSeconds(10)));
        assertTrue(util.delete("k"));
    }

    @Test
    void set_operations_delegate() {
        when(setOps.members("s")).thenReturn(Set.of("a"));
        when(setOps.add("s", "b")).thenReturn(1L);
        when(setOps.remove("s", "a")).thenReturn(1L);

        assertEquals(Set.of("a"), util.members("s"));
        assertEquals(1L, util.addToSet("s", "b"));
        assertEquals(1L, util.removeFromSet("s", "a"));
    }

    @Test
    void execute_delegates_script_with_keys_and_args() {
        DefaultRedisScript<String> script = new DefaultRedisScript<>("return 'v'", String.class);
        when(redis.execute(eq(script), anyList(), any())).thenReturn("v");

        assertEquals("v", util.execute(script, List.of("k"), "arg1"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void ping_delegates_to_connection() {
        when(redis.execute(any(RedisCallback.class))).thenReturn("PONG");

        assertEquals("PONG", util.ping());
    }
}
