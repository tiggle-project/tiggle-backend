package com.tiggle.core.auth.domain;

import java.time.Instant;

public record TokenClaims(Long memberId, TokenType tokenType, String jti, Instant issuedAt, Instant expiresAt) {}
