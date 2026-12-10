package com.tiggle.core.auth.domain;

/** Access Token과 Refresh Token의 발급 및 파싱을 추상화하는 도메인 포트입니다. */
public interface TokenProvider {

    IssuedToken issueAccessToken(Long memberId);

    IssuedToken issueRefreshToken(Long memberId);

    TokenClaims parse(String token, TokenType expectedType);
}
