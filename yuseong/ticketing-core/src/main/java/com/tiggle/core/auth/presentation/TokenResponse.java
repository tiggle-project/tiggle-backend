package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.IssuedToken;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;

/** Access Token 발급 결과를 반환하는 표준 인증 토큰 응답 DTO입니다. */
@Schema(description = "인증 토큰 발급 응답")
public record TokenResponse(
        @Schema(description = "발급된 Access Token 문자열") String accessToken,
        @Schema(description = "토큰 타입", example = "Bearer") String tokenType,

        @Schema(description = "Access Token 만료까지 남은 시간 (초)", example = "600")
        long expiresIn) {

    public static final String BEARER_TOKEN_TYPE = "Bearer";

    public static TokenResponse bearer(IssuedToken accessToken) {
        Objects.requireNonNull(accessToken, "accessToken must not be null");
        long expiresInSeconds = Math.max(0L, accessToken.ttl().toSeconds());
        return new TokenResponse(accessToken.token(), BEARER_TOKEN_TYPE, expiresInSeconds);
    }
}
