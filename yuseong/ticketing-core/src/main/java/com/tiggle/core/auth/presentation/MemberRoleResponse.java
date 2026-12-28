package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberRoleResult;
import com.tiggle.core.auth.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Objects;

/** 관리자 권한 변경 성공 시 변경된 회원 식별자와 역할을 반환하는 응답 DTO입니다. */
@Schema(description = "회원 권한 변경 응답")
public record MemberRoleResponse(
        @Schema(description = "회원 식별자", example = "1") Long id,

        @Schema(description = "변경된 회원 권한", example = "ORGANIZER")
        Role role) {

    public static MemberRoleResponse from(MemberRoleResult result) {
        Objects.requireNonNull(result, "result must not be null");
        return new MemberRoleResponse(result.id(), result.role());
    }
}
