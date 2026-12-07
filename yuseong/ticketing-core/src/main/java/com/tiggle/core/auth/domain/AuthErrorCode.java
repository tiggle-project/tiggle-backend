package com.tiggle.core.auth.domain;

import com.tiggle.core.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
    ADMIN_ROLE_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT, "AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED", "관리자 계정의 권한은 변경할 수 없습니다."),
    WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED(
            HttpStatus.CONFLICT, "AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED", "탈퇴한 회원의 권한은 변경할 수 없습니다."),
    MEMBER_ALREADY_WITHDRAWN(HttpStatus.CONFLICT, "AUTH_MEMBER_ALREADY_WITHDRAWN", "이미 탈퇴한 회원입니다."),
    ADMIN_WITHDRAWAL_NOT_ALLOWED(HttpStatus.CONFLICT, "AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED", "관리자 계정은 탈퇴할 수 없습니다."),
    EXPIRED_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_EXPIRED_TOKEN", "만료된 인증 토큰입니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "유효하지 않은 인증 토큰입니다."),
    REFRESH_TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_NOT_FOUND", "유효한 리프레시 토큰 세션을 찾을 수 없습니다."),
    REFRESH_TOKEN_REUSED(HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_REUSED", "이미 사용된 리프레시 토큰이 재사용되어 모든 세션이 종료되었습니다."),
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED", "인증이 필요합니다."),
    OAUTH2_AUTHENTICATION_FAILED(HttpStatus.UNAUTHORIZED, "AUTH_OAUTH2_AUTHENTICATION_FAILED", "소셜 로그인 인증에 실패했습니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "접근 권한이 없습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "AUTH_MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String defaultMessage;
}
