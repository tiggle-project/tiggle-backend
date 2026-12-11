package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.auth.domain.SocialProvider;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

class OAuth2UserInfoFactoryTest {

    @ParameterizedTest
    @ValueSource(strings = {"google", "GOOGLE", "Google"})
    @DisplayName("Google 제공자 식별자는 대소문자와 무관하게 GoogleOAuth2UserInfo를 생성한다")
    void createsGoogleUserInfoIgnoringCase(String registrationId) {
        Map<String, Object> attributes = Map.of(
                "sub", "google-sub-123",
                "email", "buyer@example.com",
                "name", "홍길동");

        OAuth2UserInfo userInfo = OAuth2UserInfoFactory.of(registrationId, attributes);

        assertThat(userInfo.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(userInfo.getProviderId()).isEqualTo("google-sub-123");
        assertThat(userInfo.getEmail()).isEqualTo("buyer@example.com");
        assertThat(userInfo.getName()).isEqualTo("홍길동");
    }

    @Test
    @DisplayName("지원하지 않는 소셜 제공자 식별자는 OAuth2AuthenticationException으로 거절한다")
    void rejectsUnsupportedProvider() {
        assertThatThrownBy(() -> OAuth2UserInfoFactory.of("kakao", Map.of("id", "123")))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining("kakao");
    }

    @Test
    @DisplayName("비어 있는 소셜 제공자 식별자는 OAuth2AuthenticationException으로 거절한다")
    void rejectsBlankRegistrationId() {
        assertThatThrownBy(() -> OAuth2UserInfoFactory.of(" ", Map.of()))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sub", "email", "name"})
    @DisplayName("Google 필수 속성이 누락되거나 공백이면 OAuth2AuthenticationException으로 거절한다")
    void rejectsMissingRequiredGoogleAttribute(String missingKey) {
        Map<String, Object> base = Map.of(
                "sub", "google-sub-123",
                "email", "buyer@example.com",
                "name", "홍길동");
        Map<String, Object> attributes = new java.util.HashMap<>(base);
        attributes.put(missingKey, "  ");

        assertThatThrownBy(() -> OAuth2UserInfoFactory.of("google", attributes))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .hasMessageContaining(missingKey);
    }
}
