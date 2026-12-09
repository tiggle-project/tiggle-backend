package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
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
    @DisplayName("남은 TTL이 지나면 블랙리스트에서 자동으로 만료된다")
    void expiresAutomaticallyAfterTtl() throws InterruptedException {
        String jti = UUID.randomUUID().toString();
        blacklistStore.blacklist(jti, Duration.ofMillis(500));

        assertThat(blacklistStore.isBlacklisted(jti)).isTrue();

        long deadline = System.currentTimeMillis() + 2_000L;
        while (blacklistStore.isBlacklisted(jti) && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L);
        }

        assertThat(blacklistStore.isBlacklisted(jti)).isFalse();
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
}
