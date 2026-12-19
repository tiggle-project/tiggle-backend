package com.tiggle.ticketing_core.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.ticketing_core.TestcontainersConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RedisConnectionTest {

    private final StringRedisTemplate redisTemplate;

    @Autowired
    RedisConnectionTest(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Test
    void Redis에_값을_저장하고_조회한다() {
        String key = "test:redis:" + UUID.randomUUID();

        try {
            redisTemplate.opsForValue().set(key, "connected", Duration.ofMinutes(1));

            String value = redisTemplate.opsForValue().get(key);

            assertThat(value).isEqualTo("connected");
        } finally {
            redisTemplate.delete(key);
        }
    }
}
