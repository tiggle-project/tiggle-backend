package com.tiggle.core.auth.domain;

import java.time.Duration;

public interface AccessTokenBlacklistStore {

    void blacklist(String jti, Duration remainingTtl);

    boolean isBlacklisted(String jti);
}
