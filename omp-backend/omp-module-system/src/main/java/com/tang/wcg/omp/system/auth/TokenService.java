package com.tang.wcg.omp.system.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

/**
 * 长短令牌（服务端 Redis 不透明令牌，操作即续期）。
 * <ul>
 *   <li>长令牌：密码验证通过后签发，标识用户身份，不含部门范围；</li>
 *   <li>短令牌：选定/切换部门+环境后签发，绑定当前范围，业务接口只认短令牌。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private static final String LONG_PREFIX = "omp:token:long:";
    private static final String SHORT_PREFIX = "omp:token:short:";
    private static final String USER_SHORT_INDEX_PREFIX = "omp:token:short:user:";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final StringRedisTemplate redis;

    @Value("${omp.auth.token.long-minutes:720}")
    private long longMinutes;

    @Value("${omp.auth.token.short-minutes:30}")
    private long shortMinutes;

    public Duration longTtl() {
        return Duration.ofMinutes(longMinutes);
    }

    public Duration shortTtl() {
        return Duration.ofMinutes(shortMinutes);
    }

    public String issueLong(Long userId) {
        String token = randomToken();
        redis.opsForValue().set(LONG_PREFIX + token, String.valueOf(userId), longTtl());
        return token;
    }

    /** 校验长令牌并续期；无效或过期返回 null */
    public Long validateLong(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String key = LONG_PREFIX + token;
        String value = redis.opsForValue().get(key);
        if (value == null) {
            return null;
        }
        try {
            Long userId = Long.valueOf(value);
            redis.expire(key, longTtl());
            return userId;
        } catch (NumberFormatException e) {
            redis.delete(key);
            return null;
        }
    }

    public void deleteLong(String token) {
        if (token != null && !token.isBlank()) {
            redis.delete(LONG_PREFIX + token);
        }
    }

    public String issueShort(UserPrincipal principal) {
        String token = randomToken();
        String key = SHORT_PREFIX + token;
        try {
            redis.opsForValue().set(key, MAPPER.writeValueAsString(ShortTokenData.from(principal)), shortTtl());
        } catch (Exception e) {
            throw new IllegalStateException("序列化短令牌失败", e);
        }
        String indexKey = userShortIndex(principal.getUsername());
        redis.opsForSet().add(indexKey, token);
        redis.expire(indexKey, longTtl());
        return token;
    }

    /** 校验短令牌并续期；无效或过期返回 null */
    public UserPrincipal validateShort(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String key = SHORT_PREFIX + token;
        String value = redis.opsForValue().get(key);
        if (value == null) {
            return null;
        }
        try {
            ShortTokenData data = MAPPER.readValue(value, ShortTokenData.class);
            redis.expire(key, shortTtl());
            return data.toPrincipal();
        } catch (Exception e) {
            log.warn("短令牌解析失败，已删除");
            redis.delete(key);
            return null;
        }
    }

    public void deleteShort(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        String key = SHORT_PREFIX + token;
        String value = redis.opsForValue().get(key);
        if (value != null) {
            try {
                ShortTokenData data = MAPPER.readValue(value, ShortTokenData.class);
                redis.opsForSet().remove(userShortIndex(data.username()), token);
            } catch (Exception ignored) {
                // 值已损坏时直接删 key
            }
        }
        redis.delete(key);
    }

    /** 用户/角色/部门/环境变化后清理该用户所有短令牌 */
    public void invalidateUsers(java.util.Collection<String> usernames) {
        if (usernames == null) {
            return;
        }
        usernames.forEach(this::invalidateUser);
    }

    public void invalidateUser(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        String indexKey = userShortIndex(username);
        Set<String> tokens = redis.opsForSet().members(indexKey);
        if (tokens != null) {
            tokens.forEach(token -> redis.delete(SHORT_PREFIX + token));
        }
        redis.delete(indexKey);
    }

    private String userShortIndex(String username) {
        return USER_SHORT_INDEX_PREFIX + username;
    }

    private static String randomToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
