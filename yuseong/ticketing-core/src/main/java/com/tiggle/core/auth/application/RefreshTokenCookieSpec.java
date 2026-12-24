package com.tiggle.core.auth.application;

import java.time.Duration;
import java.util.Objects;
import lombok.Builder;

/**
 * 애플리케이션 계층이 Spring Web의 {@code ResponseCookie} 타입에 의존하지 않도록
 * Refresh Token 쿠키 속성을 프레임워크 독립적으로 표현하는 값 객체입니다.
 */
@Builder
public record RefreshTokenCookieSpec(
        String name, String value, boolean httpOnly, boolean secure, String sameSite, String path, Duration maxAge) {

    public RefreshTokenCookieSpec {
        requireNonBlank(name, "name");
        Objects.requireNonNull(value, "value must not be null");
        requireNonBlank(sameSite, "sameSite");
        requireNonBlank(path, "path");
        Objects.requireNonNull(maxAge, "maxAge must not be null");
        if (maxAge.isNegative()) {
            throw new IllegalArgumentException("maxAge must not be negative");
        }
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
    }
}
