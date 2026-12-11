package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.SocialProvider;
import java.util.Map;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

/** Google OAuth2 사용자 정보(sub, email, name)를 파싱하고 검증하는 구현체입니다. */
public class GoogleOAuth2UserInfo implements OAuth2UserInfo {

    private final String providerId;
    private final String email;
    private final String name;

    public GoogleOAuth2UserInfo(Map<String, Object> attributes) {
        this.providerId = extractRequiredString(attributes, "sub");
        this.email = extractRequiredString(attributes, "email");
        this.name = extractRequiredString(attributes, "name");
    }

    @Override
    public SocialProvider getProvider() {
        return SocialProvider.GOOGLE;
    }

    @Override
    public String getProviderId() {
        return providerId;
    }

    @Override
    public String getEmail() {
        return email;
    }

    @Override
    public String getName() {
        return name;
    }

    private static String extractRequiredString(Map<String, Object> attributes, String key) {
        Object value = attributes != null ? attributes.get(key) : null;
        if (value instanceof String text && !text.isBlank()) {
            return text;
        }
        throw new OAuth2AuthenticationException(
                new OAuth2Error("invalid_user_info", "Google 사용자 정보에서 필수 속성(" + key + ")이 누락되었습니다.", null));
    }
}
