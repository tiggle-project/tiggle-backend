package com.tiggle.core.auth.application;

import java.time.Duration;

/** Refresh Token 저장소. 저장 위치는 siyeong/docs/adr/ADR-001을 따른다. */
public interface RefreshTokenStore {

    void save(String jti, Long memberId, Duration ttl);

    /**
     * 토큰을 한 번만 쓸 수 있게 원자적으로 "사용함"으로 바꾼다.
     * 처음 쓰면 ROTATED, 이미 쓴 토큰이면 REUSED, 없거나 만료됐으면 NOT_FOUND.
     */
    ConsumeResult consume(String jti, Long memberId);

    boolean exists(String jti);

    void delete(String jti, Long memberId);

    void deleteAll(Long memberId);

    enum ConsumeResult {
        ROTATED,
        REUSED,
        NOT_FOUND
    }
}
