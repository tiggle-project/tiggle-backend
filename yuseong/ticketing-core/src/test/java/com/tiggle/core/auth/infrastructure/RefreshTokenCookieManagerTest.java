package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenCookieManagerTest {

    @Test
    @DisplayName("로컬 설정(secure=false)으로 HttpOnly Refresh Token 쿠키를 생성한다")
    void createsRefreshTokenCookieWithConfiguredAttributes() {
        RefreshTokenCookieManager manager = new RefreshTokenCookieManager(new AuthCookieProperties(false));

        ResponseCookie cookie = manager.createRefreshTokenCookie("refresh-jwt-value", Duration.ofDays(14));

        assertThat(cookie.getName()).isEqualTo(RefreshTokenCookieManager.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(cookie.getValue()).isEqualTo("refresh-jwt-value");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isFalse();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(14));
    }

    @Test
    @DisplayName("운영 설정(secure=true)으로 Secure 속성이 켜진 Refresh Token 쿠키를 생성한다")
    void createsSecureRefreshTokenCookieInProduction() {
        RefreshTokenCookieManager manager = new RefreshTokenCookieManager(new AuthCookieProperties(true));

        ResponseCookie cookie = manager.createRefreshTokenCookie("refresh-jwt-value", Duration.ofDays(14));

        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.isHttpOnly()).isTrue();
    }

    @Test
    @DisplayName("만료 쿠키는 빈 값과 MaxAge 0으로 생성한다")
    void createsExpiredRefreshTokenCookie() {
        RefreshTokenCookieManager manager = new RefreshTokenCookieManager(new AuthCookieProperties(true));

        ResponseCookie cookie = manager.expireRefreshTokenCookie();

        assertThat(cookie.getName()).isEqualTo(RefreshTokenCookieManager.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(cookie.getValue()).isEmpty();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
    }
}
