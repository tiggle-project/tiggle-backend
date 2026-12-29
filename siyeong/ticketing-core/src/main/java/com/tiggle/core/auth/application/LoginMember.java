package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Role;
import java.time.Instant;

/** 인증 필터가 요청마다 만드는 현재 로그인 회원. 권한은 매 요청 DB에서 다시 읽은 값이다. */
public record LoginMember(Long memberId, Role role, String accessTokenJti, Instant accessTokenExpiresAt) {}
