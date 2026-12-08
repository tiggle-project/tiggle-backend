package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;

/** 관리자 권한 변경 성공 시 변경된 회원 식별자와 역할을 반환하는 응답 DTO입니다. */
public record MemberRoleResponse(Long id, Role role) {

    public static MemberRoleResponse from(Member member) {
        return new MemberRoleResponse(member.getId(), member.getRole());
    }
}
