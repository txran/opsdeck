package com.tang.wcg.omp.system.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 登录失败锁定：按用户名 + IP 计数，达到阈值后锁定一段时间。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private static final String KEY_PREFIX = "omp:auth:fail:";

    private final StringRedisTemplate redis;

    @Value("${omp.auth.login.max-failures:5}")
    private long maxFailures;

    @Value("${omp.auth.login.lock-minutes:15}")
    private long lockMinutes;

    public boolean isLocked(String username, String clientIp) {
        String value = redis.opsForValue().get(key(username, clientIp));
        if (value == null) {
            return false;
        }
        try {
            return Long.parseLong(value) >= maxFailures;
        } catch (NumberFormatException e) {
            redis.delete(key(username, clientIp));
            return false;
        }
    }

    public void onFailure(String username, String clientIp) {
        String key = key(username, clientIp);
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1) {
            redis.expire(key, Duration.ofMinutes(lockMinutes));
        }
    }

    public void onSuccess(String username, String clientIp) {
        redis.delete(key(username, clientIp));
    }

    private String key(String username, String clientIp) {
        return KEY_PREFIX + username + ":" + (clientIp == null ? "unknown" : clientIp);
    }
}