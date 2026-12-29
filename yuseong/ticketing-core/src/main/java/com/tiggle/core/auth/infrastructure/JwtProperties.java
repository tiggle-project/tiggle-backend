package com.tiggle.core.auth.infrastructure;

import java.time.Duration;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWT 서명 키와 Access 및 Refresh 토큰 만료 시간 설정을 보관합니다. */
@Builder
@ConfigurationProperties(prefix = "tiggle.jwt")
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {

    public JwtProperties {
        if (accessTokenTtl == null || !accessTokenTtl.isPositive()) {
            throw new IllegalArgumentException("tiggle.jwt.access-token-ttl은 0보다 큰 값이어야 합니다.");
        }
        if (refreshTokenTtl == null || !refreshTokenTtl.isPositive()) {
            throw new IllegalArgumentException("tiggle.jwt.refresh-token-ttl은 0보다 큰 값이어야 합니다.");
        }
    }
}
