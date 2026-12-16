package com.tang.wcg.omp.system.auth;

import com.tang.wcg.omp.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * 两步登录的短期预认证令牌。只存 Redis，5 分钟有效，选完范围即删除。
 */
@Service
@RequiredArgsConstructor
public class PreAuthTokenService {

    private static final String KEY_PREFIX = "omp:auth:pre:";

    private final StringRedisTemplate redis;

    @Value("${omp.auth.pre-auth-minutes:5}")
    private long preAuthMinutes;

    public String create(Long userId) {
        String token = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(KEY_PREFIX + token, String.valueOf(userId),
                Duration.ofMinutes(preAuthMinutes));
        return token;
    }

    public Long consume(String token) {
        String key = KEY_PREFIX + token;
        // 原子读取并删除，防止同一预认证令牌被并发重复消费
        String value = redis.opsForValue().getAndDelete(key);
        if (value == null) {
            throw BizException.paramError("登录已过期，请重新输入用户名密码");
        }
        return Long.valueOf(value);
    }
}