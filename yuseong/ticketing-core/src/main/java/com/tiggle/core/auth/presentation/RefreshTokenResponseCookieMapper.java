package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.RefreshTokenCookieSpec;
import java.util.Objects;
import org.springframework.http.ResponseCookie;

/**
 * {@code auth.presentation} 컨트롤러들이 {@link RefreshTokenCookieSpec}을 Spring Web의
 * {@link ResponseCookie}로 일관되게 변환하기 위해 사용하는 패키지 전용 도우미입니다.
 */
final class RefreshTokenResponseCookieMapper {

    private RefreshTokenResponseCookieMapper() {}

    static ResponseCookie toResponseCookie(RefreshTokenCookieSpec spec) {
        Objects.requireNonNull(spec, "spec must not be null");
        return ResponseCookie.from(spec.name(), spec.value())
                .httpOnly(spec.httpOnly())
                .secure(spec.secure())
                .sameSite(spec.sameSite())
                .path(spec.path())
                .maxAge(spec.maxAge())
                .build();
    }
}
