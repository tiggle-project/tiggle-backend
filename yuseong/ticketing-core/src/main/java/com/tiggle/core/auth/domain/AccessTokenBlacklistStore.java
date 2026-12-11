package com.tiggle.core.auth.domain;

import java.time.Duration;
import java.time.Instant;

public interface AccessTokenBlacklistStore {

    void blacklist(String jti, Duration remainingTtl);

    boolean isBlacklisted(String jti);

    boolean isRevoked(String jti, Long memberId, Instant issuedAt);
}
