package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RedisAccessTokenBlacklistStoreIntegrationTest {

    @Autowired
    private AccessTokenBlacklistStore blacklistStore;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("블랙리스트에 등록된 jti는 true로 조회되고 미등록 jti는 false로 조회된다")
    void blacklistsAndChecksTokenJti() {
        String blacklistedJti = UUID.randomUUID().toString();
        String unknownJti = UUID.randomUUID().toString();

        blacklistStore.blacklist(blacklistedJti, Duration.ofMinutes(5));

        assertThat(blacklistStore.isBlacklisted(blacklistedJti)).isTrue();
        assertThat(blacklistStore.isBlacklisted(unknownJti)).isFalse();
    }

    @Test
    @DisplayName("블랙리스트 등록 시 지정한 TTL이 Redis 키 만료 시간으로 설정된다")
    void setsExpectedTtlOnBlacklistKey() {
        String jti = UUID.randomUUID().toString();
        Duration ttl = Duration.ofMinutes(5);

        blacklistStore.blacklist(jti, ttl);

        assertThat(blacklistStore.isBlacklisted(jti)).isTrue();
        Long remainingSeconds = stringRedisTemplate.getExpire("auth:bl:" + jti, TimeUnit.SECONDS);
        assertThat(remainingSeconds).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(ttl.toSeconds());
    }

    @Test
    @DisplayName("남은 TTL이 0 이하이면 블랙리스트에 등록하지 않는다")
    void ignoresZeroOrNegativeTtl() {
        String zeroTtlJti = UUID.randomUUID().toString();
        String negativeTtlJti = UUID.randomUUID().toString();

        blacklistStore.blacklist(zeroTtlJti, Duration.ZERO);
        blacklistStore.blacklist(negativeTtlJti, Duration.ofSeconds(-10));

        assertThat(blacklistStore.isBlacklisted(zeroTtlJti)).isFalse();
        assertThat(blacklistStore.isBlacklisted(negativeTtlJti)).isFalse();
    }

    @Test
    @DisplayName("revoked-before 기준 시각 이하에 발급된 토큰은 isRevoked가 true를, 이후에 발급된 토큰은 false를 반환한다")
    void checksRevokedBeforeTimestampWithMillisecondPrecision() {
        Long memberId = 2001L;
        Instant revokedBefore = Instant.parse("2026-12-10T10:00:10.500Z");
        stringRedisTemplate
                .opsForValue()
                .set(
                        RedisAccessTokenBlacklistStore.REVOKED_BEFORE_KEY_PREFIX + memberId,
                        String.valueOf(revokedBefore.toEpochMilli()),
                        Duration.ofMinutes(10));

        assertThat(blacklistStore.isRevoked("jti-before", memberId, revokedBefore.minusMillis(1)))
                .isTrue();
        assertThat(blacklistStore.isRevoked("jti-exact", memberId, revokedBefore))
                .isTrue();
        assertThat(blacklistStore.isRevoked("jti-after", memberId, revokedBefore.plusMillis(1)))
                .isFalse();
    }

    @Test
    @DisplayName("단건 블랙리스트에 등록된 jti는 revoked-before가 없어도 isRevoked가 true를 반환한다")
    void isRevokedReturnsTrueWhenSingleJtiIsBlacklisted() {
        String jti = UUID.randomUUID().toString();
        blacklistStore.blacklist(jti, Duration.ofMinutes(5));

        assertThat(blacklistStore.isRevoked(jti, 2002L, Instant.now())).isTrue();
    }

    @Test
    @DisplayName("revoked-before 값이 숫자로 파싱되지 않으면 보안을 위해 Fail-Closed로 true를 반환한다")
    void isRevokedFailsClosedWhenRevokedBeforeValueIsCorrupted() {
        Long memberId = 2003L;
        stringRedisTemplate
                .opsForValue()
                .set(
                        RedisAccessTokenBlacklistStore.REVOKED_BEFORE_KEY_PREFIX + memberId,
                        "corrupted-timestamp",
                        Duration.ofMinutes(10));

        assertThat(blacklistStore.isRevoked("jti-any", memberId, Instant.now())).isTrue();
    }
}
