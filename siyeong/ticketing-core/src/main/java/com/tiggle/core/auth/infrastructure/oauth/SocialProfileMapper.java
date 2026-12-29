package com.tiggle.core.auth.infrastructure.oauth;

import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.auth.application.AuthException;
import com.tiggle.core.auth.application.SocialProfile;
import com.tiggle.core.auth.domain.SocialProvider;
import java.util.Map;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Component;

/** 제공자 응답(OAuth2User 속성)을 우리 값으로 바꾼다. 제공자를 늘리면 여기에 분기를 더한다. */
@Component
public class SocialProfileMapper {

    public SocialProfile map(OAuth2AuthenticationToken authentication) {
        SocialProvider provider = SocialProvider.fromRegistrationId(authentication.getAuthorizedClientRegistrationId());
        Map<String, Object> attributes = authentication.getPrincipal().getAttributes();
        return switch (provider) {
            // 1. Google(OIDC)은 sub, email, name 클레임을 줌
            case GOOGLE -> {
                String providerId = required(attributes, "sub");
                String email = required(attributes, "email");
                Object name = attributes.get("name");
                yield new SocialProfile(provider, providerId, email, name == null ? email : name.toString());
            }
        };
    }

    private static String required(Map<String, Object> attributes, String key) {
        Object value = attributes.get(key);
        if (value == null || value.toString().isBlank()) {
            throw new AuthException(AuthErrorCode.SOCIAL_LOGIN_FAILED);
        }
        return value.toString();
    }
}
