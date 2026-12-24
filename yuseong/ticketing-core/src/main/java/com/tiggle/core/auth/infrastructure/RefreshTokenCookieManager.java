package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.IssuedToken;
import java.time.Duration;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** Refresh Token HttpOnly 쿠키의 생성과 만료를 일관되게 관리하는 컴포넌트입니다. */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(AuthCookieProperties.class)
public class RefreshTokenCookieManager implements RefreshTokenCookieProvider {

    public static final String REFRESH_TOKEN_COOKIE_PATH = "/api/v1/auth";
    public static final String SAME_SITE_LAX = "Lax";

    private final AuthCookieProperties cookieProperties;

    @Override
    public ResponseCookie createRefreshTokenCookie(IssuedToken refreshToken) {
        Objects.requireNonNull(refreshToken, "refreshToken must not be null");
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, refreshToken.token())
                .httpOnly(true)
                .secure(cookieProperties.secure())
                .sameSite(SAME_SITE_LAX)
                .path(REFRESH_TOKEN_COOKIE_PATH)
                .maxAge(refreshToken.ttl())
                .build();
    }

    @Override
    public ResponseCookie expireRefreshTokenCookie() {
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieProperties.secure())
                .sameSite(SAME_SITE_LAX)
                .path(REFRESH_TOKEN_COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
    }
}
