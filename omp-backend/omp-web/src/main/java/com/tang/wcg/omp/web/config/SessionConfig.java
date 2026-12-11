package com.tang.wcg.omp.web.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.session.data.redis.config.annotation.web.http.EnableRedisIndexedHttpSession;

/**
 * 显式启用 Redis Session（indexed 模式），确保 RedisIndexedSessionRepository 注册，
 * 供 SpringSessionBackedSessionRegistry 做并发会话控制。
 */
@Configuration
@EnableRedisIndexedHttpSession
public class SessionConfig {
}