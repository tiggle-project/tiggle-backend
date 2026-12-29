package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;
import java.util.Objects;
import lombok.Builder;

/** 회원 엔티티를 상위 계층이나 외부 어댑터에 노출하지 않고 기본 프로필과 권한을 전달하는 불변 결과입니다. */
@Builder
public record MemberInfo(Long id, String name, String email, Role role) {

    public static MemberInfo from(Member member) {
        Objects.requireNonNull(member, "member must not be null");
        return MemberInfo.builder()
                .id(member.getId())
                .name(member.getName())
                .email(member.getEmail())
                .role(member.getRole())
                .build();
    }
}
