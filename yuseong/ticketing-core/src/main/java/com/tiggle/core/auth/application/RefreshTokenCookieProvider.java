package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.IssuedToken;

/** Refresh Token HttpOnly 쿠키 생성과 만료 계약을 정의하는 애플리케이션 포트입니다. */
public interface RefreshTokenCookieProvider {

    String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";

    /** 로그인과 토큰 재발급 응답에서 Refresh Token을 안전하게 전달하기 위해 HttpOnly 쿠키 명세를 생성합니다. */
    RefreshTokenCookieSpec createRefreshTokenCookie(IssuedToken refreshToken);

    /** 로그아웃, 회원 탈퇴 및 재발급 실패 시 브라우저의 Refresh Token을 즉시 제거하기 위해 만료 쿠키 명세를 생성합니다. */
    RefreshTokenCookieSpec expireRefreshTokenCookie();
}
