package com.tiggle.core.organizer.infrastructure;

import java.net.URI;
import java.time.Duration;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 행사 이미지 S3 Presigned URL 발급과 객체 검증에 사용하는 AWS S3 설정을 보관합니다. */
@Builder
@ConfigurationProperties(prefix = "tiggle.storage.s3")
public record S3Properties(
        String bucket,
        String region,
        String endpoint,
        boolean pathStyleAccess,
        String accessKey,
        String secretKey,
        Duration presignedUrlExpiration) {

    private static final Duration MAX_PRESIGNED_URL_EXPIRATION = Duration.ofDays(7);

    public S3Properties {
        bucket = requireNonBlank(bucket, "tiggle.storage.s3.bucket must not be blank");
        region = requireNonBlank(region, "tiggle.storage.s3.region must not be blank");
        endpoint = normalizeOptionalEndpoint(endpoint);
        accessKey = normalizeOptionalText(accessKey);
        secretKey = normalizeOptionalText(secretKey);
        // 운영 환경은 IAM Role 기반 기본 자격 증명 체인을 사용하므로 정적 키는 둘 다 비우거나 둘 다 설정해야 합니다.
        if ((accessKey == null) != (secretKey == null)) {
            throw new IllegalArgumentException(
                    "tiggle.storage.s3.access-key and secret-key must both be set or both be blank");
        }
        if (presignedUrlExpiration == null
                || presignedUrlExpiration.isZero()
                || presignedUrlExpiration.isNegative()
                || presignedUrlExpiration.compareTo(MAX_PRESIGNED_URL_EXPIRATION) > 0) {
            throw new IllegalArgumentException(
                    "tiggle.storage.s3.presigned-url-expiration must be positive and at most 7 days");
        }
    }

    public boolean hasStaticCredentials() {
        return accessKey != null && secretKey != null;
    }

    private static String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value.trim();
    }

    private static String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeOptionalEndpoint(String value) {
        String normalized = normalizeOptionalText(value);
        if (normalized == null) {
            return null;
        }
        URI parsed = URI.create(normalized);
        String scheme = parsed.getScheme();
        if (!parsed.isAbsolute()
                || scheme == null
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || parsed.getHost() == null
                || parsed.getHost().isBlank()) {
            throw new IllegalArgumentException("tiggle.storage.s3.endpoint must be an absolute http or https URI");
        }
        return normalized;
    }
}
