package com.tang.wcg.opsdeck.common.util;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Redis 公共操作工具：统一封装 StringRedisTemplate 的常用读写、过期、集合与 Lua 脚本调用。
 * <p>
 * 本身不吞异常、不改变原子性，调用方按各自语义处理失败（锁类任务可兜底，令牌/注册码必须报错）。
 */
@Component
@RequiredArgsConstructor
public class RedisUtil {

    private final StringRedisTemplate redis;

    public String get(String key) {
        return redis.opsForValue().get(key);
    }

    public void set(String key, String value) {
        redis.opsForValue().set(key, value);
    }

    public void set(String key, String value, Duration ttl) {
        redis.opsForValue().set(key, value, ttl);
    }

    /** 原子 SET NX PX；抢占成功返回 true，key 已存在返回 false */
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, value, ttl));
    }

    public boolean delete(String key) {
        return Boolean.TRUE.equals(redis.delete(key));
    }

    public boolean expire(String key, Duration ttl) {
        return Boolean.TRUE.equals(redis.expire(key, ttl));
    }

    public Long increment(String key) {
        return redis.opsForValue().increment(key);
    }

    public Long addToSet(String key, String... values) {
        return redis.opsForSet().add(key, values);
    }

    public Set<String> members(String key) {
        return redis.opsForSet().members(key);
    }

    public Long removeFromSet(String key, String... values) {
        return redis.opsForSet().remove(key, values);
    }

    public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
        return redis.execute(script, keys, args);
    }

    public String ping() {
        return redis.execute((RedisCallback<String>) connection -> connection.ping());
    }
}
