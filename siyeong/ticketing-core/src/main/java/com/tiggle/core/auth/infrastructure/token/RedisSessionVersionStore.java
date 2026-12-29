package com.tiggle.core.auth.infrastructure.token;

import com.tiggle.core.auth.application.SessionVersionStore;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * {@code auth:session-version:{memberId}}. 키가 없으면 0으로 본다.
 * TTL을 Access Token 수명으로 두는 이유: 키가 만료될 무렵에는 올리기 전에 발급한 토큰도 모두 만료돼 있다.
 */
@Component
public class RedisSessionVersionStore implements SessionVersionStore {

    private final StringRedisTemplate redisTemplate;

    public RedisSessionVersionStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public long current(Long memberId) {
        String value = redisTemplate.opsForValue().get(key(memberId));
        return value == null ? 0L : Long.parseLong(value);
    }

    @Override
    public void increase(Long memberId, Duration ttl) {
        redisTemplate.opsForValue().increment(key(memberId));
        redisTemplate.expire(key(memberId), ttl);
    }

    private static String key(Long memberId) {
        return "auth:session-version:" + memberId;
    }
}
