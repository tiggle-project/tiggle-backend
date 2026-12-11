package com.tiggle.core.auth.domain;

import java.time.Duration;

public interface RefreshTokenStore {

    void save(Long memberId, String jti, Duration ttl);

    void rotate(Long memberId, String oldJti, String newJti, Duration ttl);

    void delete(Long memberId, String jti);

    void deleteAll(Long memberId);
}
