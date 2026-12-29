package com.tiggle.core.auth.application;

import java.time.Duration;

/** 로그아웃·탈퇴한 Access Token을 만료될 때까지 거절하기 위한 목록 */
public interface AccessTokenBlacklist {

    void add(String jti, Duration ttl);

    boolean contains(String jti);
}
