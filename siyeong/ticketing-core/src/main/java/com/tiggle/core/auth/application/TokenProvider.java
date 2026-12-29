package com.tiggle.core.auth.application;

import java.time.Duration;

/** 토큰 서명과 검증. 구현은 infrastructure에 둔다. */
public interface TokenProvider {

    String createAccessToken(Long memberId, String jti, long sessionVersion);

    String createRefreshToken(Long memberId, String jti);

    /** 서명, 만료, 종류를 확인한다. 실패하면 {@link AuthException}을 던진다. */
    TokenClaims parse(String token, TokenType expectedType);

    Duration accessTokenLifetime();

    Duration refreshTokenLifetime();
}
