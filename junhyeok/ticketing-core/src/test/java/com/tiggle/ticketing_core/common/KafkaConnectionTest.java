package com.tiggle.ticketing_core.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.ticketing_core.TestcontainersConfiguration;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class KafkaConnectionTest {

    private final KafkaAdmin kafkaAdmin;

    @Autowired
    KafkaConnectionTest(KafkaAdmin kafkaAdmin) {
        this.kafkaAdmin = kafkaAdmin;
    }

    @Test
    void Kafka_브로커_정보를_조회한다() throws Exception {
        try (AdminClient client = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {

            var nodes = client.describeCluster().nodes().get(10, TimeUnit.SECONDS);

            assertThat(nodes).hasSize(1);
        }
    }
}
