package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.domain.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;

/** 인증 및 토큰 관리 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Auth", description = "인증 및 토큰 관리 API")
public interface AuthControllerDocs {

    @Operation(
            summary = "토큰 재발급",
            description = "HttpOnly refresh_token 쿠키를 검증하고 세션을 회전해 새 Access Token과 새 Refresh Token 쿠키를 발급합니다.")
    @SecurityRequirements
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "토큰 재발급 성공"),
        @ApiResponse(responseCode = "401", description = "쿠키 누락, 만료, 변조, 탈퇴 회원 또는 토큰 재사용 탐지")
    })
    TokenResponse refreshTokens(
            @Parameter(hidden = true) String refreshToken, @Parameter(hidden = true) HttpServletResponse response);

    @Operation(summary = "로그아웃", description = "현재 Access Token을 블랙리스트에 등록하고 본인 Refresh Token 세션을 정리한 뒤 쿠키를 만료합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "로그아웃 성공"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 Access Token")
    })
    ResponseEntity<Void> logout(
            @Parameter(hidden = true) AuthenticatedMember authenticatedMember,
            @Parameter(hidden = true) String refreshToken);
}
