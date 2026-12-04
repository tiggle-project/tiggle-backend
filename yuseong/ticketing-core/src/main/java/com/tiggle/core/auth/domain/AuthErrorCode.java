package com.tiggle.core.auth.domain;

import com.tiggle.core.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {
    AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED(
            HttpStatus.CONFLICT, "AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED", "관리자 계정의 권한은 변경할 수 없습니다."),
    AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED(
            HttpStatus.CONFLICT, "AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED", "탈퇴한 회원의 권한은 변경할 수 없습니다."),
    AUTH_MEMBER_ALREADY_WITHDRAWN(HttpStatus.CONFLICT, "AUTH_MEMBER_ALREADY_WITHDRAWN", "이미 탈퇴한 회원입니다."),
    AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED(HttpStatus.CONFLICT, "AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED", "관리자 계정은 탈퇴할 수 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String defaultMessage;
}
