package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class OAuth2PropertiesTest {

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:3000/oauth2/callback", "https://tiggle.dev/oauth2/callback"})
    @DisplayName("http 또는 https 절대 URI이면 OAuth2Properties가 정상 생성된다")
    void createsWithValidHttpOrHttpsUri(String validUri) {
        OAuth2Properties properties = new OAuth2Properties(validUri);

        assertThat(properties.redirectUri()).isEqualTo(validUri);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "   ",
                "/oauth2/callback",
                "javascript:alert(1)",
                "ftp://example.com/callback",
                "https:///missing-host",
                "http://bad uri"
            })
    @DisplayName("비어 있거나 http/https 절대 URI가 아니면 기동 시 IllegalArgumentException이 발생한다")
    void rejectsBlankOrInvalidRedirectUri(String invalidUri) {
        assertThatThrownBy(() -> new OAuth2Properties(invalidUri)).isInstanceOf(IllegalArgumentException.class);
    }
}
