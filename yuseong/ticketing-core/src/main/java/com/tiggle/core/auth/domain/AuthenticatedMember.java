package com.tiggle.core.auth.domain;

import java.util.Objects;

/** SecurityContext에 저장되는 인증 완료 회원 주체입니다. */
public record AuthenticatedMember(Long memberId, Role role) {

    public AuthenticatedMember {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Objects.requireNonNull(role, "role must not be null");
    }
}
