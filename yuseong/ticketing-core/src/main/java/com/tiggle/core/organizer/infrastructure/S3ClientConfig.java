package com.tiggle.core.organizer.infrastructure;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** S3Properties 설정을 바탕으로 AWS SDK v2 S3Client와 S3Presigner 빈을 구성합니다. */
@Configuration
@EnableConfigurationProperties(S3Properties.class)
public class S3ClientConfig {

    private final Duration apiCallAttemptTimeout;
    private final Duration apiCallTimeout;

    public S3ClientConfig(
            @Value("${tiggle.storage.s3.api-call-attempt-timeout:3s}") Duration apiCallAttemptTimeout,
            @Value("${tiggle.storage.s3.api-call-timeout:8s}") Duration apiCallTimeout) {
        Objects.requireNonNull(apiCallAttemptTimeout, "apiCallAttemptTimeout must not be null");
        Objects.requireNonNull(apiCallTimeout, "apiCallTimeout must not be null");
        if (apiCallAttemptTimeout.isZero() || apiCallAttemptTimeout.isNegative()) {
            throw new IllegalArgumentException("apiCallAttemptTimeout must be positive");
        }
        if (apiCallTimeout.isZero() || apiCallTimeout.isNegative()) {
            throw new IllegalArgumentException("apiCallTimeout must be positive");
        }
        if (apiCallAttemptTimeout.compareTo(apiCallTimeout) > 0) {
            throw new IllegalArgumentException("apiCallAttemptTimeout must not exceed apiCallTimeout");
        }
        this.apiCallAttemptTimeout = apiCallAttemptTimeout;
        this.apiCallTimeout = apiCallTimeout;
    }

    @Bean(destroyMethod = "close")
    public S3Client s3Client(S3Properties properties) {
        // 외부 S3 저장소 응답 지연으로 스레드가 장시간 점유되는 것을 막기 위해 시도당 타임아웃과 전체 호출 타임아웃을 설정합니다.
        ClientOverrideConfiguration overrideConfiguration = ClientOverrideConfiguration.builder()
                .apiCallAttemptTimeout(apiCallAttemptTimeout)
                .apiCallTimeout(apiCallTimeout)
                .build();
        S3ClientBuilder builder = S3Client.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(credentialsProvider(properties))
                .serviceConfiguration(s3Configuration(properties))
                .overrideConfiguration(overrideConfiguration);
        if (properties.endpoint() != null) {
            builder.endpointOverride(URI.create(properties.endpoint()));
        }
        return builder.build();
    }

    @Bean(destroyMethod = "close")
    public S3Presigner s3Presigner(S3Properties properties) {
        S3Presigner.Builder builder = S3Presigner.builder()
                .region(Region.of(properties.region()))
                .credentialsProvider(credentialsProvider(properties))
                .serviceConfiguration(s3Configuration(properties));
        if (properties.endpoint() != null) {
            builder.endpointOverride(URI.create(properties.endpoint()));
        }
        return builder.build();
    }

    private static S3Configuration s3Configuration(S3Properties properties) {
        return S3Configuration.builder()
                .pathStyleAccessEnabled(properties.pathStyleAccess())
                .build();
    }

    private static AwsCredentialsProvider credentialsProvider(S3Properties properties) {
        // 정적 키는 LocalStack 등 로컬 및 테스트 전용이며, 운영에서는 기본 자격 증명 체인(IAM Role)을 사용합니다.
        if (properties.hasStaticCredentials()) {
            return StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
        }
        return DefaultCredentialsProvider.builder().build();
    }
}
