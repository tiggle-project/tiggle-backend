package com.tiggle.core.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

@Builder
public record IssuedToken(String token, TokenType tokenType, String jti, Instant issuedAt, Instant expiresAt) {

    public Duration ttl() {
        Objects.requireNonNull(issuedAt, "issuedAt must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
        return Duration.between(issuedAt, expiresAt);
    }
}
