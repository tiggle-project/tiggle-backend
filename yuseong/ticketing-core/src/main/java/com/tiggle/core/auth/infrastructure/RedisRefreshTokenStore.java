package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.common.error.BusinessException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class RedisRefreshTokenStore implements RefreshTokenStore {

    private static final String TOKEN_KEY_PREFIX = "auth:rt:";
    private static final String USER_SET_KEY_PREFIX = "auth:user-rt:";
    private static final String ACTIVE_PREFIX = "ACTIVE:";

    private static final String RESULT_ROTATED = "ROTATED";
    private static final String RESULT_NOT_FOUND = "NOT_FOUND";
    private static final String RESULT_REUSED = "REUSED";

    private final StringRedisTemplate stringRedisTemplate;
    private final DefaultRedisScript<String> rotateScript;

    public RedisRefreshTokenStore(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = Objects.requireNonNull(stringRedisTemplate, "stringRedisTemplate must not be null");
        this.rotateScript = loadRotateScript();
    }

    @Override
    public void save(Long memberId, String jti, Duration ttl) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        validateJti(jti, "jti");
        validatePositiveTtl(ttl);

        String userSetKey = userSetKey(memberId);
        stringRedisTemplate.opsForValue().set(tokenKey(jti), activeValue(memberId), ttl);
        stringRedisTemplate.opsForSet().add(userSetKey, jti);
        stringRedisTemplate.expire(userSetKey, ttl);
    }

    @Override
    public void rotate(Long memberId, String oldJti, String newJti, Duration ttl) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        validateJti(oldJti, "oldJti");
        validateJti(newJti, "newJti");
        validatePositiveTtl(ttl);

        String result = stringRedisTemplate.execute(
                rotateScript,
                List.of(tokenKey(oldJti), tokenKey(newJti), userSetKey(memberId)),
                String.valueOf(memberId),
                newJti,
                String.valueOf(ttl.toMillis()),
                TOKEN_KEY_PREFIX);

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
        stringRedisTemplate.opsForSet().remove(userSetKey(memberId), jti);
    }

    @Override
    public void deleteAll(Long memberId) {
        Objects.requireNonNull(memberId, "memberId must not be null");

        String userSetKey = userSetKey(memberId);
        Set<String> jtis = stringRedisTemplate.opsForSet().members(userSetKey);
        if (jtis != null && !jtis.isEmpty()) {
            List<String> tokenKeys = jtis.stream().map(this::tokenKey).toList();
            stringRedisTemplate.delete(tokenKeys);
        }
        stringRedisTemplate.delete(userSetKey);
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

    private String userSetKey(Long memberId) {
        return USER_SET_KEY_PREFIX + memberId;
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
