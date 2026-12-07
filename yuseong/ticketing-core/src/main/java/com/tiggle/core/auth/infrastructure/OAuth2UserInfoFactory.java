package com.tiggle.core.auth.infrastructure;

import java.util.Locale;
import java.util.Map;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/** OAuth2 registrationId에 맞는 OAuth2UserInfo 구현체를 생성하는 팩토리입니다. */
public final class OAuth2UserInfoFactory {

    private OAuth2UserInfoFactory() {}

    public static OAuth2UserInfo of(String registrationId, Map<String, Object> attributes) {
        if (registrationId == null || registrationId.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("unsupported_provider", "소셜 로그인 제공자 식별자가 비어 있습니다.", null));
        }
        String normalized = registrationId.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "google" -> new GoogleOAuth2UserInfo(attributes);
            default ->
                throw new OAuth2AuthenticationException(
                        new OAuth2Error("unsupported_provider", "지원하지 않는 소셜 로그인 제공자입니다: " + registrationId, null));
        };
    }
}
