package com.tiggle.core.auth.infrastructure.token;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 토큰 서명 키와 수명. 수명 결정(Access 15분, Refresh 14일)은 siyeong/docs/decisions.md에 있다.
 *
 * @param secret HS256 서명 키. 32바이트 이상이어야 하며 환경 변수(JWT_SECRET)로만 넣는다.
 */
@ConfigurationProperties(prefix = "tiggle.jwt")
public record JwtProperties(String issuer, String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {}
