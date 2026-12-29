package com.tiggle.core.auth.application;

import java.time.Duration;

/**
 * 회원별 세션 버전. 모든 세션을 끊을 때 버전을 올리면, 그 전에 발급한 Access Token은
 * 토큰 안의 버전이 현재 버전보다 낮아져 인증 필터에서 거절된다.
 */
public interface SessionVersionStore {

    long current(Long memberId);

    void increase(Long memberId, Duration ttl);
}
