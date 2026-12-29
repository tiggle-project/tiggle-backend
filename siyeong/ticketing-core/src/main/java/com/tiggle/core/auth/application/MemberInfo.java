package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;

public record MemberInfo(Long id, String name, String email, Role role) {

    public static MemberInfo from(Member member) {
        return new MemberInfo(member.getId(), member.getName(), member.getEmail(), member.getRole());
    }
}
