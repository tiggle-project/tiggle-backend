package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@EnableConfigurationProperties(JwtProperties.class)
public class RedisRefreshTokenStore implements RefreshTokenStore {

    private static final String TOKEN_KEY_PREFIX = "auth:rt:";
    private static final String USER_INDEX_KEY_PREFIX = "auth:user-rt:";
    private static final String ACTIVE_PREFIX = "ACTIVE:";

    private static final String RESULT_ROTATED = "ROTATED";
    private static final String RESULT_NOT_FOUND = "NOT_FOUND";
    private static final String RESULT_REUSED = "REUSED";

    private final StringRedisTemplate stringRedisTemplate;
    private final Clock clock;
    private final JwtProperties jwtProperties;
    private final DefaultRedisScript<String> rotateScript;

    public RedisRefreshTokenStore(StringRedisTemplate stringRedisTemplate, Clock clock, JwtProperties jwtProperties) {
        this.stringRedisTemplate = Objects.requireNonNull(stringRedisTemplate, "stringRedisTemplate must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.jwtProperties = Objects.requireNonNull(jwtProperties, "jwtProperties must not be null");
        this.rotateScript = loadRotateScript();
    }

    @Override
    public void save(Long memberId, String jti, Duration ttl) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        validateJti(jti, "jti");
        validatePositiveTtl(ttl);

        String userIndexKey = userIndexKey(memberId);
        long nowEpochMillis = clock.millis();
        long expiresAtEpochMillis = nowEpochMillis + ttl.toMillis();
        stringRedisTemplate.opsForValue().set(tokenKey(jti), activeValue(memberId), ttl);
        stringRedisTemplate.opsForZSet().removeRangeByScore(userIndexKey, Double.NEGATIVE_INFINITY, (double)
                nowEpochMillis);
        stringRedisTemplate.opsForZSet().add(userIndexKey, jti, (double) expiresAtEpochMillis);
        stringRedisTemplate.expire(userIndexKey, ttl);
    }

    @Override
    public void rotate(Long memberId, String oldJti, String newJti, Duration ttl) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        validateJti(oldJti, "oldJti");
        validateJti(newJti, "newJti");
        validatePositiveTtl(ttl);

        long nowEpochMillis = clock.millis();
        long expiresAtEpochMillis = nowEpochMillis + ttl.toMillis();
        long accessTokenTtlMillis = jwtProperties.accessTokenTtl().toMillis();
        String result = stringRedisTemplate.execute(
                rotateScript,
                List.of(tokenKey(oldJti), tokenKey(newJti), userIndexKey(memberId), revokedBeforeKey(memberId)),
                String.valueOf(memberId),
                newJti,
                String.valueOf(ttl.toMillis()),
                TOKEN_KEY_PREFIX,
                String.valueOf(nowEpochMillis),
                String.valueOf(expiresAtEpochMillis),
                String.valueOf(accessTokenTtlMillis));

        if (RESULT_ROTATED.equals(result)) {
            return;
        }
        if (RESULT_REUSED.equals(result)) {
            log.warn("리프레시 토큰 재사용이 탐지되어 사용자의 모든 세션을 종료합니다. memberId={}, jti={}", memberId, oldJti);
            throw new BusinessException(AuthErrorCode.REFRESH_TOKEN_REUSED);
        }
        if (RESULT_NOT_FOUND.equals(result) || result == null) {
            throw new BusinessException(AuthErrorCode.REFRESH_TOKEN_NOT_FOUND);
        }
        throw new IllegalStateException("Unexpected rotate-refresh-token.lua result: " + result);
    }

    @Override
    public void delete(Long memberId, String jti) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        validateJti(jti, "jti");

        stringRedisTemplate.delete(tokenKey(jti));
        stringRedisTemplate.opsForZSet().remove(userIndexKey(memberId), jti);
    }

    @Override
    public void deleteAll(Long memberId) {
        Objects.requireNonNull(memberId, "memberId must not be null");

        String userIndexKey = userIndexKey(memberId);
        Set<String> jtis = stringRedisTemplate.opsForZSet().range(userIndexKey, 0, -1);
        if (jtis != null && !jtis.isEmpty()) {
            List<String> tokenKeys = jtis.stream().map(this::tokenKey).toList();
            stringRedisTemplate.delete(tokenKeys);
        }
        stringRedisTemplate.delete(userIndexKey);
    }

    private DefaultRedisScript<String> loadRotateScript() {
        DefaultRedisScript<String> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource("redis/rotate-refresh-token.lua"));
        script.setResultType(String.class);
        return script;
    }

    private String tokenKey(String jti) {
        return TOKEN_KEY_PREFIX + jti;
    }

    private String userIndexKey(Long memberId) {
        return USER_INDEX_KEY_PREFIX + memberId;
    }

    private String revokedBeforeKey(Long memberId) {
        return RedisAccessTokenBlacklistStore.REVOKED_BEFORE_KEY_PREFIX + memberId;
    }

    private String activeValue(Long memberId) {
        return ACTIVE_PREFIX + memberId;
    }

    private void validateJti(String jti, String fieldName) {
        if (jti == null || jti.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
    }

    private void validatePositiveTtl(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
    }
}
