package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RedisAccessTokenBlacklistStore implements AccessTokenBlacklistStore {

    static final String REVOKED_BEFORE_KEY_PREFIX = "auth:revoked-before:";

    private static final String KEY_PREFIX = "auth:bl:";
    private static final String BLACKLIST_VALUE = "1";

    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public void blacklist(String jti, Duration remainingTtl) {
        if (jti == null || jti.isBlank()) {
            throw new IllegalArgumentException("jti must not be blank");
        }
        // 이미 만료된 Access Token으로 인한 불필요한 Redis 적재를 방지하기 위해 블랙리스트 등록을 생략합니다.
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

    @Override
    public boolean isRevoked(String jti, Long memberId, Instant issuedAt) {
        if (jti == null || jti.isBlank() || memberId == null || issuedAt == null) {
            return false;
        }
        List<String> values = stringRedisTemplate.opsForValue().multiGet(List.of(key(jti), revokedBeforeKey(memberId)));
        if (values == null || values.isEmpty()) {
            return false;
        }
        if (values.get(0) != null) {
            return true;
        }
        if (values.size() < 2 || values.get(1) == null) {
            return false;
        }
        return isIssuedAtOrBeforeRevokedTime(memberId, issuedAt, values.get(1));
    }

    private boolean isIssuedAtOrBeforeRevokedTime(Long memberId, Instant issuedAt, String rawRevokedBeforeMillis) {
        try {
            long revokedBeforeMillis = Long.parseLong(rawRevokedBeforeMillis);
            return issuedAt.toEpochMilli() <= revokedBeforeMillis;
        } catch (NumberFormatException ex) {
            log.warn(
                    "손상된 액세스 토큰 일괄 무효화 기준 시각이 감지되어 보안을 위해 토큰을 차단합니다. memberId={}, rawValue={}",
                    memberId,
                    rawRevokedBeforeMillis,
                    ex);
            return true;
        }
    }

    private String key(String jti) {
        return KEY_PREFIX + jti;
    }

    private String revokedBeforeKey(Long memberId) {
        return REVOKED_BEFORE_KEY_PREFIX + memberId;
    }
}
