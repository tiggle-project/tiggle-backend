package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;
import java.util.Objects;

/** 관리자 권한 변경 결과를 엔티티 노출 없이 전달하는 불변 결과입니다. */
public record MemberRoleResult(Long id, Role role) {

    public static MemberRoleResult from(Member member) {
        Objects.requireNonNull(member, "member must not be null");
        return new MemberRoleResult(member.getId(), member.getRole());
    }
}
