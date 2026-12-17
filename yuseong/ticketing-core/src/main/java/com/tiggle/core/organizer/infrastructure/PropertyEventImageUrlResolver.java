package com.tiggle.core.organizer.infrastructure;

import com.tiggle.core.organizer.application.EventImageUrlResolver;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** 설정된 공개 베이스 URL과 객체 키의 슬래시 경계를 정규화해 이미지 절대 URL을 조합합니다. */
@Component
@EnableConfigurationProperties(StorageProperties.class)
public class PropertyEventImageUrlResolver implements EventImageUrlResolver {

    private final String normalizedBaseUrl;

    public PropertyEventImageUrlResolver(StorageProperties storageProperties) {
        this.normalizedBaseUrl = stripTrailingSlashes(storageProperties.publicBaseUrl());
    }

    @Override
    public String resolve(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey must not be blank");
        }
        String normalizedKey = stripLeadingSlashes(objectKey.trim());
        if (normalizedKey.isEmpty()) {
            throw new IllegalArgumentException("objectKey must not consist only of slashes");
        }
        return normalizedBaseUrl + "/" + normalizedKey;
    }

    private static String stripTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }

    private static String stripLeadingSlashes(String value) {
        int start = 0;
        while (start < value.length() && value.charAt(start) == '/') {
            start++;
        }
        return value.substring(start);
    }
}
