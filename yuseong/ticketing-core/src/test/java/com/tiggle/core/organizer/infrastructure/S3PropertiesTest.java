package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class S3PropertiesTest {

    @Test
    @DisplayName("로컬 및 테스트용 정적 자격 증명과 커스텀 엔드포인트 설정을 정규화해 생성한다")
    void createsWithStaticCredentialsAndCustomEndpoint() {
        S3Properties properties = new S3Properties(
                " tiggle-events ",
                " ap-northeast-2 ",
                " http://localhost:4566 ",
                true,
                " test-access ",
                " test-secret ",
                Duration.ofMinutes(5));

        assertThat(properties.bucket()).isEqualTo("tiggle-events");
        assertThat(properties.region()).isEqualTo("ap-northeast-2");
        assertThat(properties.endpoint()).isEqualTo("http://localhost:4566");
        assertThat(properties.pathStyleAccess()).isTrue();
        assertThat(properties.hasStaticCredentials()).isTrue();
        assertThat(properties.presignedUrlExpiration()).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    @DisplayName("운영 환경처럼 엔드포인트와 정적 키를 비워 두면 기본 자격 증명 체인 모드로 생성한다")
    void createsWithoutStaticCredentialsAndEndpointForProduction() {
        S3Properties properties =
                new S3Properties("tiggle-events-prod", "ap-northeast-2", "   ", false, "", null, Duration.ofMinutes(5));

        assertThat(properties.endpoint()).isNull();
        assertThat(properties.accessKey()).isNull();
        assertThat(properties.secretKey()).isNull();
        assertThat(properties.hasStaticCredentials()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("버킷명이나 리전이 비어 있으면 예외를 던진다")
    void rejectsBlankBucketOrRegion(String blank) {
        assertThatThrownBy(
                        () -> new S3Properties(blank, "ap-northeast-2", null, false, null, null, Duration.ofMinutes(5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> new S3Properties("tiggle-events", blank, null, false, null, null, Duration.ofMinutes(5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/relative/path", "ftp://localhost:4566"})
    @DisplayName("커스텀 엔드포인트가 절대 http 또는 https URI가 아니면 예외를 던진다")
    void rejectsInvalidEndpoint(String invalidEndpoint) {
        assertThatThrownBy(() -> new S3Properties(
                        "tiggle-events", "ap-northeast-2", invalidEndpoint, true, null, null, Duration.ofMinutes(5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("정적 키 중 accessKey나 secretKey 하나만 설정되면 예외를 던진다")
    void rejectsPartialStaticCredentials() {
        assertThatThrownBy(() -> new S3Properties(
                        "tiggle-events", "ap-northeast-2", null, false, "only-access", "", Duration.ofMinutes(5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3Properties(
                        "tiggle-events", "ap-northeast-2", null, false, null, "only-secret", Duration.ofMinutes(5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Presigned URL 만료 시간이 null이거나 0 이하이거나 7일을 초과하면 예외를 던진다")
    void rejectsInvalidPresignedUrlExpiration() {
        assertThatThrownBy(() -> new S3Properties("tiggle-events", "ap-northeast-2", null, false, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        new S3Properties("tiggle-events", "ap-northeast-2", null, false, null, null, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3Properties(
                        "tiggle-events", "ap-northeast-2", null, false, null, null, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new S3Properties(
                        "tiggle-events", "ap-northeast-2", null, false, null, null, Duration.ofDays(8)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
