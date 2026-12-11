package com.tiggle.core.auth.infrastructure;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** OAuth2 로그인 성공 후 리다이렉트할 프론트엔드 콜백 설정을 보관합니다. */
@ConfigurationProperties(prefix = "tiggle.oauth2")
public record OAuth2Properties(String redirectUri) {

    public OAuth2Properties {
        if (redirectUri == null || redirectUri.isBlank()) {
            throw new IllegalArgumentException("tiggle.oauth2.redirect-uri must not be blank");
        }
        URI parsed = URI.create(redirectUri);
        String scheme = parsed.getScheme();
        if (!parsed.isAbsolute()
                || scheme == null
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || parsed.getHost() == null
                || parsed.getHost().isBlank()) {
            throw new IllegalArgumentException("tiggle.oauth2.redirect-uri must be an absolute http or https URI");
        }
    }
}
