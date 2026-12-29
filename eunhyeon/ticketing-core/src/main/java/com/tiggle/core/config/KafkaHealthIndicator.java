package com.tiggle.core.config;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.common.KafkaException;
import org.springframework.boot.actuate.autoconfigure.health.ConditionalOnEnabledHealthIndicator;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

// Spring Boot에는 Kafka 헬스 체크가 없어 직접 둔다. management.health.kafka.enabled로 켠다.
@Component("kafkaHealthIndicator")
@ConditionalOnEnabledHealthIndicator("kafka")
class KafkaHealthIndicator implements HealthIndicator {

    private static final int TIMEOUT_MS = 3_000;
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(1);

    private final Map<String, Object> adminConfig;

    KafkaHealthIndicator(KafkaAdmin kafkaAdmin) {
        Map<String, Object> config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
        // 기본 대기 시간(60초)이면 브로커가 죽었을 때 헬스 응답이 그만큼 늦어진다.
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, TIMEOUT_MS);
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, TIMEOUT_MS);
        this.adminConfig = Map.copyOf(config);
    }

    @Override
    public Health health() {
        AdminClient client;
        try {
            client = AdminClient.create(adminConfig);
        } catch (KafkaException e) {
            // 주소를 해석하지 못하면 클라이언트를 만드는 단계에서 실패한다.
            return Health.down(e).build();
        }
        return check(client);
    }

    private Health check(AdminClient client) {
        try {
            client.describeCluster().clusterId().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
            return Health.up().build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Health.down(e).build();
        } catch (ExecutionException | TimeoutException e) {
            return Health.down(e).build();
        } finally {
            client.close(CLOSE_TIMEOUT);
        }
    }
}
