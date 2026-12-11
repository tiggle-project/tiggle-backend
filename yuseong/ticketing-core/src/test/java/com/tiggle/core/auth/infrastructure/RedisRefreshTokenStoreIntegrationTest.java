package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RedisRefreshTokenStoreIntegrationTest {

    private static final Duration REFRESH_TTL = Duration.ofMinutes(5);

    @Autowired
    private RefreshTokenStore refreshTokenStore;

    @Autowired
    private AccessTokenBlacklistStore accessTokenBlacklistStore;

    @Autowired
    private JwtProperties jwtProperties;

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
    @DisplayName("활성 Refresh Token을 회전하면 기존 토큰은 USED로 전이되고 새 활성 토큰이 저장된다")
    void rotatesActiveTokenToUsedAndStoresNewActiveToken() {
        Long memberId = 1001L;
        String oldJti = UUID.randomUUID().toString();
        String newJti = UUID.randomUUID().toString();
        refreshTokenStore.save(memberId, oldJti, REFRESH_TTL);

        refreshTokenStore.rotate(memberId, oldJti, newJti, REFRESH_TTL);

        assertThat(stringRedisTemplate.opsForValue().get("auth:rt:" + oldJti)).isEqualTo("USED:" + memberId);
        assertThat(stringRedisTemplate.opsForValue().get("auth:rt:" + newJti)).isEqualTo("ACTIVE:" + memberId);
        assertThat(stringRedisTemplate.opsForZSet().range("auth:user-rt:" + memberId, 0, -1))
                .contains(oldJti, newJti);
    }

    @Test
    @DisplayName("이미 USED 상태인 Refresh Token으로 재발급을 시도하면 재사용 탐지 예외가 발생하고 사용자의 모든 세션이 삭제된다")
    void reusedTokenThrowsAndRevokesAllUserSessions() {
        Long memberId = 1002L;
        String device1OldJti = UUID.randomUUID().toString();
        String device1NewJti = UUID.randomUUID().toString();
        String device2ActiveJti = UUID.randomUUID().toString();

        refreshTokenStore.save(memberId, device1OldJti, REFRESH_TTL);
        refreshTokenStore.save(memberId, device2ActiveJti, REFRESH_TTL);
        refreshTokenStore.rotate(memberId, device1OldJti, device1NewJti, REFRESH_TTL);

        long beforeReuseMillis = System.currentTimeMillis();
        assertThatThrownBy(() -> refreshTokenStore.rotate(
                        memberId, device1OldJti, UUID.randomUUID().toString(), REFRESH_TTL))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_REUSED);
        long afterReuseMillis = System.currentTimeMillis();

        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device1OldJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device1NewJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device2ActiveJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:user-rt:" + memberId)).isFalse();

        String revokedBeforeKey = RedisAccessTokenBlacklistStore.REVOKED_BEFORE_KEY_PREFIX + memberId;
        String rawRevokedBefore = stringRedisTemplate.opsForValue().get(revokedBeforeKey);
        assertThat(rawRevokedBefore).isNotNull();
        assertThat(Long.parseLong(rawRevokedBefore))
                .isGreaterThanOrEqualTo(beforeReuseMillis)
                .isLessThanOrEqualTo(afterReuseMillis);
        Long revokedBeforeTtl = stringRedisTemplate.getExpire(revokedBeforeKey, TimeUnit.SECONDS);
        assertThat(revokedBeforeTtl)
                .isNotNull()
                .isGreaterThan(0L)
                .isLessThanOrEqualTo(jwtProperties.accessTokenTtl().toSeconds());
    }

    @Test
    @DisplayName("존재하지 않거나 다른 회원의 Refresh Token으로 회전을 시도하면 REFRESH_TOKEN_NOT_FOUND 예외가 발생한다")
    void missingOrForeignTokenThrowsNotFound() {
        Long ownerId = 1003L;
        Long otherMemberId = 1004L;
        String ownerJti = UUID.randomUUID().toString();
        refreshTokenStore.save(ownerId, ownerJti, REFRESH_TTL);

        assertThatThrownBy(() -> refreshTokenStore.rotate(
                        ownerId, UUID.randomUUID().toString(), UUID.randomUUID().toString(), REFRESH_TTL))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_NOT_FOUND);

        assertThatThrownBy(() -> refreshTokenStore.rotate(
                        otherMemberId, ownerJti, UUID.randomUUID().toString(), REFRESH_TTL))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_NOT_FOUND);

        // 다른 회원의 잘못된 요청이 원래 소유자의 세션을 훼손하지 않아야 합니다.
        assertThat(stringRedisTemplate.opsForValue().get("auth:rt:" + ownerJti)).isEqualTo("ACTIVE:" + ownerId);
    }

    @Test
    @DisplayName("동일한 활성 Refresh Token에 대해 동시에 회전을 요청하면 정확히 한 요청만 성공하고 나머지는 재사용 탐지로 차단된다")
    void concurrentRotationAllowsOnlyOneWinnerAndRevokesOnCollision() throws Exception {
        Long memberId = 1005L;
        String initialJti = UUID.randomUUID().toString();
        refreshTokenStore.save(memberId, initialJti, REFRESH_TTL);

        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger reusedCount = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threads; i++) {
                String candidateNewJti = UUID.randomUUID().toString();
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        refreshTokenStore.rotate(memberId, initialJti, candidateNewJti, REFRESH_TTL);
                        successCount.incrementAndGet();
                    } catch (BusinessException e) {
                        if (e.getErrorCode() == AuthErrorCode.REFRESH_TOKEN_REUSED) {
                            reusedCount.incrementAndGet();
                        } else {
                            throw e;
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }));
            }

            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(reusedCount.get()).isEqualTo(1);
        assertThat(stringRedisTemplate.hasKey("auth:user-rt:" + memberId)).isFalse();
    }

    @Test
    @DisplayName("단일 세션 삭제는 해당 토큰만 제거하고 다른 기기 세션은 유지한다")
    void deleteRemovesOnlyTargetSession() {
        Long memberId = 1006L;
        String targetJti = UUID.randomUUID().toString();
        String otherJti = UUID.randomUUID().toString();
        refreshTokenStore.save(memberId, targetJti, REFRESH_TTL);
        refreshTokenStore.save(memberId, otherJti, REFRESH_TTL);

        refreshTokenStore.delete(memberId, targetJti);

        assertThat(stringRedisTemplate.hasKey("auth:rt:" + targetJti)).isFalse();
        assertThat(stringRedisTemplate.opsForValue().get("auth:rt:" + otherJti)).isEqualTo("ACTIVE:" + memberId);
        assertThat(stringRedisTemplate.opsForZSet().range("auth:user-rt:" + memberId, 0, -1))
                .containsExactly(otherJti);
    }

    @Test
    @DisplayName("전체 세션 삭제는 해당 회원의 모든 Refresh Token과 세션 인덱스를 제거한다")
    void deleteAllRemovesAllUserSessions() {
        Long memberId = 1007L;
        String jti1 = UUID.randomUUID().toString();
        String jti2 = UUID.randomUUID().toString();
        refreshTokenStore.save(memberId, jti1, REFRESH_TTL);
        refreshTokenStore.save(memberId, jti2, REFRESH_TTL);

        refreshTokenStore.deleteAll(memberId);

        assertThat(stringRedisTemplate.hasKey("auth:rt:" + jti1)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:rt:" + jti2)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:user-rt:" + memberId)).isFalse();
    }

    @Test
    @DisplayName("새 Refresh Token을 저장할 때 세션 인덱스에서 만료 시각이 지난 과거 jti가 자동 제거된다")
    void saveRemovesExpiredEntriesFromSessionIndex() {
        Long memberId = 1008L;
        String userIndexKey = "auth:user-rt:" + memberId;
        String expiredJti = UUID.randomUUID().toString();
        String activeJti = UUID.randomUUID().toString();
        String newJti = UUID.randomUUID().toString();

        refreshTokenStore.save(memberId, activeJti, REFRESH_TTL);
        long pastScore = Instant.now().minusSeconds(10).toEpochMilli();
        stringRedisTemplate.opsForZSet().add(userIndexKey, expiredJti, pastScore);

        refreshTokenStore.save(memberId, newJti, REFRESH_TTL);

        assertThat(stringRedisTemplate.opsForZSet().range(userIndexKey, 0, -1))
                .containsExactlyInAnyOrder(activeJti, newJti);
        assertThat(stringRedisTemplate.opsForZSet().score(userIndexKey, newJti))
                .isNotNull()
                .isGreaterThan((double) System.currentTimeMillis());
    }

    @Test
    @DisplayName("Refresh Token을 회전할 때 세션 인덱스에서 만료 시각이 지난 과거 jti가 자동 제거된다")
    void rotateRemovesExpiredEntriesFromSessionIndex() {
        Long memberId = 1009L;
        String userIndexKey = "auth:user-rt:" + memberId;
        String expiredJti = UUID.randomUUID().toString();
        String oldJti = UUID.randomUUID().toString();
        String newJti = UUID.randomUUID().toString();

        refreshTokenStore.save(memberId, oldJti, REFRESH_TTL);
        long pastScore = Instant.now().minusSeconds(10).toEpochMilli();
        stringRedisTemplate.opsForZSet().add(userIndexKey, expiredJti, pastScore);

        refreshTokenStore.rotate(memberId, oldJti, newJti, REFRESH_TTL);

        assertThat(stringRedisTemplate.opsForZSet().range(userIndexKey, 0, -1))
                .containsExactlyInAnyOrder(oldJti, newJti);
        assertThat(stringRedisTemplate.opsForZSet().score(userIndexKey, newJti))
                .isNotNull()
                .isGreaterThan((double) System.currentTimeMillis());
    }

    @Test
    @DisplayName("지연된 재사용 요청이 과거 기준 시각을 전달하더라도 Redis 실행 시점 시각으로 먼저 회전한 Access Token을 차단한다")
    void delayedReuseRequestWithStaleClockStillRevokesNewerAccessToken() {
        Long memberId = 1010L;
        String oldJti = UUID.randomUUID().toString();
        String newJti = UUID.randomUUID().toString();
        refreshTokenStore.save(memberId, oldJti, REFRESH_TTL);

        // 요청 B가 5초 전 시각을 샘플링한 뒤 Lua 실행 전에 지연된 상황을 과거 고정 Clock으로 재현합니다.
        Clock staleClock = Clock.fixed(Instant.now().minusSeconds(5), ZoneOffset.UTC);
        RedisRefreshTokenStore delayedStore =
                new RedisRefreshTokenStore(stringRedisTemplate, staleClock, jwtProperties);

        // 요청 A가 더 늦은 시각에 Access Token을 발급하고 먼저 회전에 성공합니다.
        Instant accessTokenIssuedAt = Instant.now();
        refreshTokenStore.rotate(memberId, oldJti, newJti, REFRESH_TTL);

        // 뒤늦게 도착한 요청 B가 과거 시각으로 재사용을 탐지해도 Redis 실행 시점 시각이 적용되어야 합니다.
        assertThatThrownBy(() ->
                        delayedStore.rotate(memberId, oldJti, UUID.randomUUID().toString(), REFRESH_TTL))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_REUSED);

        assertThat(accessTokenBlacklistStore.isRevoked("access-jti-a", memberId, accessTokenIssuedAt))
                .isTrue();
    }
}
