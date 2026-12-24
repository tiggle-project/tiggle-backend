package com.tiggle.core.auth.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.application.RefreshTokenCookieSpec;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenResponseCookieMapperTest {

    @Test
    @DisplayName("RefreshTokenCookieSpec의 모든 속성을 ResponseCookie로 변환한다")
    void mapsCookieSpecAttributesToResponseCookie() {
        RefreshTokenCookieSpec spec = RefreshTokenCookieSpec.builder()
                .name(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME)
                .value("refresh-jwt-value")
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(Duration.ofDays(14))
                .build();

        ResponseCookie cookie = RefreshTokenResponseCookieMapper.toResponseCookie(spec);

        assertThat(cookie.getName()).isEqualTo(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(cookie.getValue()).isEqualTo("refresh-jwt-value");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(14));
        assertThat(cookie.toString())
                .contains("refresh_token=refresh-jwt-value")
                .contains("Path=/api/v1/auth")
                .contains("Max-Age=1209600")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Lax");
    }

    @Test
    @DisplayName("spec이 null이면 명확한 메시지의 NullPointerException을 던진다")
    void throwsNullPointerExceptionWhenSpecIsNull() {
        assertThatThrownBy(() -> RefreshTokenResponseCookieMapper.toResponseCookie(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("spec must not be null");
    }
}
