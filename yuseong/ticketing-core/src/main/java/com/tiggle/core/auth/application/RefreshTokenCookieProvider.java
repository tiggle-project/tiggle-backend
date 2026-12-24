package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.IssuedToken;
import org.springframework.http.ResponseCookie;

/** Refresh Token HttpOnly 쿠키 생성과 만료 계약을 정의하는 애플리케이션 포트입니다. */
public interface RefreshTokenCookieProvider {

    String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";

    /** 재발급 및 로그인 응답에 실을 Refresh Token HttpOnly 쿠키를 생성합니다. */
    ResponseCookie createRefreshTokenCookie(IssuedToken refreshToken);

    /** 로그아웃, 회원 탈퇴 및 재발급 실패 시 브라우저의 Refresh Token 쿠키를 만료시키는 쿠키를 생성합니다. */
    ResponseCookie expireRefreshTokenCookie();
}
