package com.tiggle.core;

import java.net.URI;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

/** S3 통합 테스트에서만 임포트하는 Testcontainers LocalStack 구성과 테스트 버킷 초기화 설정입니다. */
@TestConfiguration(proxyBeanMethods = false)
public class LocalStackTestcontainersConfiguration {

    public static final String TEST_BUCKET = "tiggle-events-test";

    @Bean
    LocalStackContainer localStackContainer() {
        return new LocalStackContainer(DockerImageName.parse("localstack/localstack:4.0"))
                .withServices(LocalStackContainer.Service.S3)
                // LocalStack은 기본적으로 Presigned URL 서명 검증을 건너뛰므로 실제 S3와 동일하게 검증을 활성화합니다.
                .withEnv("S3_SKIP_SIGNATURE_VALIDATION", "0");
    }

    @Bean
    DynamicPropertyRegistrar localStackProperties(LocalStackContainer localStackContainer) {
        ensureBucketCreated(localStackContainer);
        URI endpoint = localStackContainer.getEndpoint();
        return registry -> {
            registry.add("tiggle.storage.public-base-url", () -> endpoint + "/" + TEST_BUCKET);
            registry.add("tiggle.storage.s3.bucket", () -> TEST_BUCKET);
            registry.add("tiggle.storage.s3.region", localStackContainer::getRegion);
            registry.add("tiggle.storage.s3.endpoint", endpoint::toString);
            registry.add("tiggle.storage.s3.path-style-access", () -> "true");
            registry.add("tiggle.storage.s3.access-key", localStackContainer::getAccessKey);
            registry.add("tiggle.storage.s3.secret-key", localStackContainer::getSecretKey);
        };
    }

    private static void ensureBucketCreated(LocalStackContainer container) {
        if (!container.isRunning()) {
            container.start();
        }
        try (S3Client client = S3Client.builder()
                .endpointOverride(container.getEndpoint())
                .region(Region.of(container.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(container.getAccessKey(), container.getSecretKey())))
                .serviceConfiguration(
                        S3Configuration.builder().pathStyleAccessEnabled(true).build())
                .build()) {
            try {
                client.headBucket(
                        HeadBucketRequest.builder().bucket(TEST_BUCKET).build());
            } catch (S3Exception e) {
                client.createBucket(
                        CreateBucketRequest.builder().bucket(TEST_BUCKET).build());
            }
        }
    }
}
