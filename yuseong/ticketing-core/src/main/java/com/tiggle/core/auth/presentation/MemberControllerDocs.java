package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 회원 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Member", description = "회원 정보 및 탈퇴 API")
public interface MemberControllerDocs {

    @Operation(summary = "내 정보 조회", description = "현재 인증된 회원의 식별자, 이름, 이메일, 권한 정보를 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "내 정보 조회 성공"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "404", description = "활성 회원을 찾을 수 없음")
    })
    MemberMeResponse getMyInfo(@Parameter(hidden = true) AuthenticatedMember authenticatedMember);

    @Operation(summary = "회원 탈퇴", description = "현재 인증된 회원을 논리 삭제하고 모든 Refresh 세션과 현재 Access Token을 무효화합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "회원 탈퇴 성공 및 Refresh Token 쿠키 만료"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "404", description = "회원을 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "관리자 계정 탈퇴 불가, 이미 탈퇴한 회원 또는 진행 중인 예약 존재")
    })
    ResponseEntity<Void> withdrawMe(@Parameter(hidden = true) AuthenticatedMember authenticatedMember);
}
