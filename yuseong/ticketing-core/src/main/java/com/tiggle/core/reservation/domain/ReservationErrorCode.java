package com.tiggle.core.reservation.domain;

import com.tiggle.core.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReservationErrorCode implements ErrorCode {
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "RSV_NOT_FOUND", "예약을 찾을 수 없습니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "RSV_ACCESS_DENIED", "해당 예약에 대한 접근 권한이 없습니다."),
    CANCEL_NOT_ALLOWED(HttpStatus.CONFLICT, "RSV_CANCEL_NOT_ALLOWED", "현재 예약 상태에서는 취소할 수 없습니다."),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT, "RSV_EXPIRED", "예약 선점 시간이 만료되었습니다."),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT, "RSV_INVALID_STATUS_TRANSITION", "현재 예약 상태에서는 요청한 상태로 전환할 수 없습니다."),
    ACTIVE_RESERVATION_EXISTS(HttpStatus.CONFLICT, "RSV_ACTIVE_RESERVATION_EXISTS", "진행 중인 예약이 있어 탈퇴할 수 없습니다."),
    SEAT_LOCK_TIMEOUT(HttpStatus.CONFLICT, "RSV_SEAT_LOCK_TIMEOUT", "좌석 잠금 대기 시간이 초과되었습니다. 잠시 후 다시 시도해 주세요."),
    SEAT_LOCK_CONFLICT(HttpStatus.CONFLICT, "RSV_SEAT_LOCK_CONFLICT", "좌석 선점 중 충돌이 발생했습니다. 잠시 후 다시 시도해 주세요."),
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "RSV_INVALID_INPUT", "예약 입력값이 올바르지 않습니다.");

    private final HttpStatus status;
    private final String code;
    private final String defaultMessage;
}
