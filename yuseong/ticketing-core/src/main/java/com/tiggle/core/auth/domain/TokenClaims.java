package com.tiggle.core.auth.domain;

import java.time.Instant;
import lombok.Builder;

@Builder
public record TokenClaims(Long memberId, TokenType tokenType, String jti, Instant issuedAt, Instant expiresAt) {}
