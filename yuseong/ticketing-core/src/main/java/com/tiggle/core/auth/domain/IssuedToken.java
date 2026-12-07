package com.tiggle.core.auth.domain;

import java.time.Instant;

public record IssuedToken(String token, TokenType tokenType, String jti, Instant issuedAt, Instant expiresAt) {}
