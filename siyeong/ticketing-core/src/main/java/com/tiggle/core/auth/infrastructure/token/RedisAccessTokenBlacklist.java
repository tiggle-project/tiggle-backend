package com.tiggle.core.auth.infrastructure.token;

import com.tiggle.core.auth.application.AccessTokenBlacklist;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** {@code auth:bl:{jti}} 키를 Access Token의 남은 수명만큼 둔다. 만료되면 Redis가 알아서 지운다. */
@Component
public class RedisAccessTokenBlacklist implements AccessTokenBlacklist {

    private final StringRedisTemplate redisTemplate;

    public RedisAccessTokenBlacklist(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void add(String jti, Duration ttl) {
        redisTemplate.opsForValue().set(key(jti), "1", ttl);
    }

    @Override
    public boolean contains(String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key(jti)));
    }

    private static String key(String jti) {
        return "auth:bl:" + jti;
    }
}
