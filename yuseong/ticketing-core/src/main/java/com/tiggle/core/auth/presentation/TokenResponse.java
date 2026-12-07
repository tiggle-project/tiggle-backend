package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.IssuedToken;
import java.time.Duration;

/** Access Token 발급 결과를 반환하는 표준 인증 토큰 응답 DTO입니다. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    public static final String BEARER_TOKEN_TYPE = "Bearer";

    public static TokenResponse bearer(IssuedToken accessToken) {
        long expiresInSeconds = Math.max(
                0L,
                Duration.between(accessToken.issuedAt(), accessToken.expiresAt())
                        .toSeconds());
        return new TokenResponse(accessToken.token(), BEARER_TOKEN_TYPE, expiresInSeconds);
    }
}
