package com.tiggle.core.auth.domain;

import java.time.Instant;

public record IssuedToken(String token, String jti, Instant issuedAt, Instant expiresAt) {}
