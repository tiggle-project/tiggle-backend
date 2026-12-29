package com.tiggle.core.auth.application;

import java.time.Instant;

/** 서명을 확인한 토큰에서 꺼낸 값 */
public record TokenClaims(
        Long memberId, String jti, TokenType type, long sessionVersion, Instant issuedAt, Instant expiresAt) {}
