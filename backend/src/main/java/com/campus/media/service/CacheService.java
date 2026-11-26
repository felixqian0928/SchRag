package com.campus.media.service;

import com.campus.media.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

/**
 * Redis 封装：未读通知数缓存 + JWT 注销黑名单。
 * 设计原则是"可以没有 Redis"：连接失败时静默降级为直接查库，业务不受影响。
 * 失败后 30 秒内不再重试，避免每次请求都等超时。
 */
@Service
public class CacheService {

    private static final Logger log = LoggerFactory.getLogger(CacheService.class);
    private static final long BACKOFF_MILLIS = 30_000L;

    private final StringRedisTemplate redis;
    private final boolean enabled;
    private volatile long retryAfter = 0L;

    public CacheService(StringRedisTemplate redis, AppProperties properties) {
        this.redis = redis;
        this.enabled = properties.getCache().isEnabled();
    }

    public boolean isAvailable() {
        return enabled && System.currentTimeMillis() >= retryAfter && ping();
    }

    public OptionalLong getCount(String key) {
        if (!usable()) {
            return OptionalLong.empty();
        }
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? OptionalLong.empty() : OptionalLong.of(Long.parseLong(value));
        } catch (Exception ex) {
            degrade(ex);
            return OptionalLong.empty();
        }
    }

    public void putCount(String key, long value, Duration ttl) {
        if (!usable()) {
            return;
        }
        try {
            redis.opsForValue().set(key, Long.toString(value), ttl.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            degrade(ex);
        }
    }

    public void evict(String key) {
        if (!usable()) {
            return;
        }
        try {
            redis.delete(key);
        } catch (Exception ex) {
            degrade(ex);
        }
    }

    /**
     * 注销时把 token 指纹写入黑名单，TTL 覆盖 token 剩余有效期即可。
     */
    public void blacklistToken(String token, Duration ttl) {
        if (!usable()) {
            return;
        }
        try {
            redis.opsForValue().set(blacklistKey(token), "1", ttl.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            degrade(ex);
        }
    }

    public boolean isTokenBlacklisted(String token) {
        if (!usable()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redis.hasKey(blacklistKey(token)));
        } catch (Exception ex) {
            degrade(ex);
            return false;
        }
    }

    public String blacklistKey(String token) {
        return "campus:jwt:blacklist:" + sha256(token);
    }

    private boolean usable() {
        return enabled && System.currentTimeMillis() >= retryAfter;
    }

    private boolean ping() {
        try {
            redis.execute((org.springframework.data.redis.core.RedisCallback<String>) connection ->
                    connection.ping());
            return true;
        } catch (Exception ex) {
            degrade(ex);
            return false;
        }
    }

    private void degrade(Exception ex) {
        retryAfter = System.currentTimeMillis() + BACKOFF_MILLIS;
        log.debug("Redis 不可用，已降级为直接查库：{}", ex.getMessage());
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
