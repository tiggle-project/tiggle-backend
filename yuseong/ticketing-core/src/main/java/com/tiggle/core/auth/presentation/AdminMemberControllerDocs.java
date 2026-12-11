package com.tiggle.core.auth.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 관리자 회원 관리 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Admin Member", description = "관리자 회원 권한 관리 API")
public interface AdminMemberControllerDocs {

    @Operation(summary = "회원 주최자 권한 부여 및 회수", description = "관리자가 대상 회원에게 ORGANIZER 권한을 부여하거나 BUYER로 회수합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "회원 권한 변경 성공"),
        @ApiResponse(responseCode = "400", description = "유효하지 않은 권한 요청 값"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "관리자 권한 부족"),
        @ApiResponse(responseCode = "404", description = "대상 회원을 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "관리자 계정 또는 탈퇴 회원의 권한 변경 불가")
    })
    MemberRoleResponse updateMemberRole(
            @Parameter(description = "권한을 변경할 회원 식별자") Long memberId, UpdateMemberRoleRequest request);
}
