package com.tiggle.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TicketingCoreApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Test
    @DisplayName("Testcontainers PostgreSQL 17과 연동되어 Flyway 초기 마이그레이션이 적용된다")
    void contextLoadsAndAppliesFlywayMigration() {
        Integer appliedCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE version = '1'
                  AND script = 'V1__init.sql'
                  AND success = TRUE
                """, Integer.class);

        assertThat(appliedCount).isEqualTo(1);
    }

    @Test
    @DisplayName("GET /actuator/health가 200 OK와 UP 상태를 반환한다")
    void actuatorHealthReturnsUp() {
        ResponseEntity<JsonNode> response = restTemplate.getForEntity("/actuator/health", JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status").asText()).isEqualTo("UP");
    }

    @Test
    @DisplayName("Testcontainers Redis 7과 연동되어 기본 쓰기와 읽기가 동작한다")
    void redisContainerSupportsBasicReadWrite() {
        String key = "tiggle:health:test";
        stringRedisTemplate.opsForValue().set(key, "ok", Duration.ofSeconds(10));

        assertThat(stringRedisTemplate.opsForValue().get(key)).isEqualTo("ok");
        stringRedisTemplate.delete(key);
    }
}
