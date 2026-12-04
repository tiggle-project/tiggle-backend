package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.common.error.BusinessException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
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
    private StringRedisTemplate stringRedisTemplate;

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
        assertThat(stringRedisTemplate.opsForSet().members("auth:user-rt:" + memberId))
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

        assertThatThrownBy(() -> refreshTokenStore.rotate(
                        memberId, device1OldJti, UUID.randomUUID().toString(), REFRESH_TTL))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_REUSED);

        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device1OldJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device1NewJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:rt:" + device2ActiveJti)).isFalse();
        assertThat(stringRedisTemplate.hasKey("auth:user-rt:" + memberId)).isFalse();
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
        assertThat(stringRedisTemplate.opsForSet().members("auth:user-rt:" + memberId))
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
}
