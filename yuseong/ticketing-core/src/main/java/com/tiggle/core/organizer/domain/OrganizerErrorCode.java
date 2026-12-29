package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.error.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum OrganizerErrorCode implements ErrorCode {
    EVENT_NOT_FOUND(HttpStatus.NOT_FOUND, "ORG_EVENT_NOT_FOUND", "행사를 찾을 수 없습니다."),
    EVENT_FORBIDDEN(HttpStatus.FORBIDDEN, "ORG_EVENT_FORBIDDEN", "해당 행사에 대한 권한이 없습니다."),
    EVENT_NOT_MODIFIABLE(HttpStatus.CONFLICT, "ORG_EVENT_NOT_MODIFIABLE", "예매가 오픈되었거나 마감된 회차가 있어 행사를 수정할 수 없습니다."),
    INVALID_EVENT_INPUT(HttpStatus.BAD_REQUEST, "ORG_INVALID_EVENT_INPUT", "행사 입력값이 올바르지 않습니다."),
    SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "ORG_SCHEDULE_NOT_FOUND", "회차를 찾을 수 없습니다."),
    SCHEDULE_NOT_BOOKABLE(HttpStatus.CONFLICT, "ORG_SCHEDULE_NOT_BOOKABLE", "현재 예매할 수 없는 회차입니다."),
    INVALID_SCHEDULE_TIME(
            HttpStatus.BAD_REQUEST, "ORG_INVALID_SCHEDULE_TIME", "회차 예매 오픈 시각, 마감 시각, 공연 일시 순서가 올바르지 않습니다."),
    INVALID_SCHEDULE_STATUS_TRANSITION(
            HttpStatus.CONFLICT, "ORG_INVALID_SCHEDULE_STATUS_TRANSITION", "현재 회차 상태에서는 요청한 상태로 전환할 수 없습니다."),
    SEAT_LAYOUT_NOT_MODIFIABLE(
            HttpStatus.CONFLICT, "ORG_SEAT_LAYOUT_NOT_MODIFIABLE", "오픈 대기 상태의 회차에서만 좌석 배치를 변경할 수 있습니다."),
    INVALID_SEAT_GRADE_INPUT(HttpStatus.BAD_REQUEST, "ORG_INVALID_SEAT_GRADE_INPUT", "좌석 등급과 가격 정보가 올바르지 않습니다."),
    INVALID_SEAT_INPUT(HttpStatus.BAD_REQUEST, "ORG_INVALID_SEAT_INPUT", "좌석 좌표 정보가 올바르지 않습니다."),
    INVALID_SEAT_SELECTION(HttpStatus.BAD_REQUEST, "ORG_INVALID_SEAT_SELECTION", "선택한 좌석 정보가 올바르지 않습니다."),
    SEAT_NOT_AVAILABLE(HttpStatus.CONFLICT, "ORG_SEAT_NOT_AVAILABLE", "이미 선점되었거나 판매된 좌석입니다."),
    INVALID_SEAT_STATUS_TRANSITION(
            HttpStatus.CONFLICT, "ORG_INVALID_SEAT_STATUS_TRANSITION", "현재 좌석 상태에서는 요청한 상태로 전환할 수 없습니다."),
    INVALID_IMAGE_TYPE(HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_TYPE", "허용되지 않은 이미지 형식입니다."),
    INVALID_IMAGE_SIZE(HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_SIZE", "이미지 파일 크기는 1바이트 이상 5MB 이하여야 합니다."),
    INVALID_IMAGE_KEY(HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_KEY", "이미지 객체 키 형식이 올바르지 않습니다."),
    EVENT_IMAGE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "ORG_EVENT_IMAGE_LIMIT_EXCEEDED", "행사당 이미지는 최대 5장까지 등록할 수 있습니다."),
    IMAGE_NOT_UPLOADED(HttpStatus.BAD_REQUEST, "ORG_IMAGE_NOT_UPLOADED", "S3에 업로드된 이미지를 찾을 수 없습니다."),
    DUPLICATE_IMAGE_KEY(HttpStatus.CONFLICT, "ORG_DUPLICATE_IMAGE_KEY", "이미 등록된 이미지 객체 키입니다."),
    IMAGE_STORAGE_ERROR(HttpStatus.BAD_GATEWAY, "ORG_IMAGE_STORAGE_ERROR", "이미지 저장소와 통신하는 중 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String code;
    private final String defaultMessage;
}
