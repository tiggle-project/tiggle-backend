package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.TokenType;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenCookieManagerTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

    @Test
    @DisplayName("로컬 설정(secure=false)으로 HttpOnly Refresh Token 쿠키를 생성한다")
    void createsRefreshTokenCookieWithConfiguredAttributes() {
        RefreshTokenCookieManager manager = new RefreshTokenCookieManager(new AuthCookieProperties(false));
        IssuedToken refreshToken =
                new IssuedToken("refresh-jwt-value", TokenType.REFRESH, "rt-jti-1", NOW, NOW.plus(Duration.ofDays(14)));

        ResponseCookie cookie = manager.createRefreshTokenCookie(refreshToken);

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
        IssuedToken refreshToken =
                new IssuedToken("refresh-jwt-value", TokenType.REFRESH, "rt-jti-2", NOW, NOW.plus(Duration.ofDays(14)));

        ResponseCookie cookie = manager.createRefreshTokenCookie(refreshToken);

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
