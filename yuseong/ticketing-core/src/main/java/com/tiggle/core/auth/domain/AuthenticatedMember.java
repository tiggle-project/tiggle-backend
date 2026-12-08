package com.tiggle.core.auth.domain;

import java.time.Instant;
import java.util.Objects;

/** SecurityContext에 저장되는 인증 완료 회원 주체입니다. */
public record AuthenticatedMember(Long memberId, Role role, String accessTokenJti, Instant accessTokenExpiresAt) {

    public AuthenticatedMember {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Objects.requireNonNull(role, "role must not be null");
        if (accessTokenJti == null || accessTokenJti.isBlank()) {
            throw new IllegalArgumentException("accessTokenJti must not be blank");
        }
        Objects.requireNonNull(accessTokenExpiresAt, "accessTokenExpiresAt must not be null");
    }
}
