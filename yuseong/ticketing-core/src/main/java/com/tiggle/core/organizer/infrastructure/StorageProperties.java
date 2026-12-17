package com.tiggle.core.organizer.infrastructure;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 행사 이미지 공개 URL 조합에 사용하는 스토리지 설정을 보관합니다. */
@ConfigurationProperties(prefix = "tiggle.storage")
public record StorageProperties(String publicBaseUrl) {

    public StorageProperties {
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) {
            throw new IllegalArgumentException("tiggle.storage.public-base-url must not be blank");
        }
        URI parsed = URI.create(publicBaseUrl.trim());
        String scheme = parsed.getScheme();
        if (!parsed.isAbsolute()
                || scheme == null
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || parsed.getHost() == null
                || parsed.getHost().isBlank()) {
            throw new IllegalArgumentException("tiggle.storage.public-base-url must be an absolute http or https URI");
        }
        publicBaseUrl = publicBaseUrl.trim();
    }
}
