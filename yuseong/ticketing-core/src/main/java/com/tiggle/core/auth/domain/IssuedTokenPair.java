package com.tiggle.core.auth.domain;

import java.util.Objects;

/** 함께 발급된 Access Token과 Refresh Token 쌍을 담는 불변 값 객체입니다. */
public record IssuedTokenPair(IssuedToken accessToken, IssuedToken refreshToken) {

    public IssuedTokenPair {
        Objects.requireNonNull(accessToken, "accessToken은 null일 수 없습니다.");
        Objects.requireNonNull(refreshToken, "refreshToken은 null일 수 없습니다.");
        if (accessToken.tokenType() != TokenType.ACCESS) {
            throw new IllegalArgumentException("accessToken의 타입은 ACCESS여야 합니다.");
        }
        if (refreshToken.tokenType() != TokenType.REFRESH) {
            throw new IllegalArgumentException("refreshToken의 타입은 REFRESH여야 합니다.");
        }
    }
}
