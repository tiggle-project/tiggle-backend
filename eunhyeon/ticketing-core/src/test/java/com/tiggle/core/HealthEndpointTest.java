package com.tiggle.core;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

class HealthEndpointTest {

    // 인프라 profile을 켜지 않으면 띄우지 않은 인프라 때문에 DOWN이 되지 않는다.
    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    class WithoutInfraProfile {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void healthIsUpWithoutInfraComponents() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components.db").doesNotExist())
                    .andExpect(jsonPath("$.components.redis").doesNotExist())
                    .andExpect(jsonPath("$.components.kafka").doesNotExist());
        }
    }

    // 아무도 쓰지 않는 포트를 가리켜 Kafka가 없는 상황을 만든다.
    @Nested
    @SpringBootTest(properties = "spring.kafka.bootstrap-servers=127.0.0.1:1")
    @AutoConfigureMockMvc
    @ActiveProfiles("kafka")
    class WithKafkaProfileAndNoBroker {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void healthIsDownWhenKafkaIsUnreachable() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value("DOWN"))
                    .andExpect(jsonPath("$.components.kafka.status").value("DOWN"))
                    .andExpect(jsonPath("$.components.kafka.details").doesNotExist());
        }
    }

    // 해석할 수 없는 호스트면 Kafka 클라이언트를 만드는 단계에서 실패한다.
    @Nested
    @SpringBootTest(properties = "spring.kafka.bootstrap-servers=broker.invalid:9092")
    @AutoConfigureMockMvc
    @ActiveProfiles("kafka")
    class WithKafkaProfileAndUnresolvableBroker {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void healthIsDownWhenKafkaClientCannotBeCreated() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value("DOWN"))
                    .andExpect(jsonPath("$.components.kafka.status").value("DOWN"));
        }
    }
}
