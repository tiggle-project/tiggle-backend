package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;

/** 내 정보 조회 API의 응답 본문을 표현하는 불변 레코드입니다. */
public record MemberMeResponse(Long id, String name, String email, Role role) {

    public static MemberMeResponse from(Member member) {
        return new MemberMeResponse(member.getId(), member.getName(), member.getEmail(), member.getRole());
    }
}
