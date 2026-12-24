package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.services.s3.S3Client;

class S3ClientConfigTest {

    @Test
    @DisplayName("S3Client 빈은 외부 저장소 지연에 대비해 API 호출 및 시도 타임아웃을 설정한다")
    void configuresApiCallTimeoutsOnS3Client() {
        S3ClientConfig config = new S3ClientConfig(Duration.ofSeconds(3), Duration.ofSeconds(8));
        S3Properties properties = new S3Properties(
                "tiggle-events-test",
                "ap-northeast-2",
                "http://localhost:4566",
                true,
                "test-access",
                "test-secret",
                Duration.ofMinutes(5));

        try (S3Client s3Client = config.s3Client(properties)) {
            ClientOverrideConfiguration overrideConfig =
                    s3Client.serviceClientConfiguration().overrideConfiguration();

            assertThat(overrideConfig.apiCallAttemptTimeout()).contains(Duration.ofSeconds(3));
            assertThat(overrideConfig.apiCallTimeout()).contains(Duration.ofSeconds(8));
        }
    }

    @Test
    @DisplayName("시도 타임아웃이나 전체 타임아웃이 0 이하이면 생성자에서 예외를 던진다")
    void rejectsNonPositiveTimeouts() {
        assertThatThrownBy(() -> new S3ClientConfig(Duration.ZERO, Duration.ofSeconds(8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3ClientConfig(Duration.ofSeconds(-1), Duration.ofSeconds(8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3ClientConfig(Duration.ofSeconds(3), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3ClientConfig(Duration.ofSeconds(3), Duration.ofSeconds(-2)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("시도 타임아웃이 전체 호출 타임아웃보다 크면 생성자에서 예외를 던진다")
    void rejectsAttemptTimeoutExceedingTotalTimeout() {
        assertThatThrownBy(() -> new S3ClientConfig(Duration.ofSeconds(9), Duration.ofSeconds(8)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
