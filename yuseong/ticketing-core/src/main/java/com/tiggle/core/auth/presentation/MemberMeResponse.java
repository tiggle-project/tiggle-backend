package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberInfo;
import com.tiggle.core.auth.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;
import lombok.Builder;

/** 내 정보 조회 API의 응답 본문을 표현하는 불변 레코드입니다. */
@Builder
@Schema(description = "내 정보 조회 응답")
public record MemberMeResponse(
        @Schema(description = "회원 식별자", example = "1") Long id,
        @Schema(description = "회원 이름", example = "홍길동") String name,

        @Schema(description = "회원 이메일", example = "hong@example.com")
        String email,

        @Schema(description = "회원 권한", example = "BUYER") Role role) {

    public static MemberMeResponse from(MemberInfo member) {
        Objects.requireNonNull(member, "member must not be null");
        return MemberMeResponse.builder()
                .id(member.id())
                .name(member.name())
                .email(member.email())
                .role(member.role())
                .build();
    }
}
