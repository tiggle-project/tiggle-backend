package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RedisAccessTokenBlacklistStore implements AccessTokenBlacklistStore {

    private static final String KEY_PREFIX = "auth:bl:";
    private static final String BLACKLIST_VALUE = "1";

    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public void blacklist(String jti, Duration remainingTtl) {
        if (jti == null || jti.isBlank()) {
            throw new IllegalArgumentException("jti must not be blank");
        }
        // 이미 만료된 Access Token은 Redis에 불필요하게 적재하지 않고 무시합니다.
        if (remainingTtl == null || remainingTtl.isZero() || remainingTtl.isNegative()) {
            return;
        }
        stringRedisTemplate.opsForValue().set(key(jti), BLACKLIST_VALUE, remainingTtl);
    }

    @Override
    public boolean isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(key(jti)));
    }

    private String key(String jti) {
        return KEY_PREFIX + jti;
    }
}
