package com.tiggle.core.reservation.domain;

import com.tiggle.core.common.error.BusinessException;
import lombok.Builder;

/** 예매 시점의 좌석 좌표와 등급명 및 가격 스냅샷을 도메인 생성 경계로 전달하는 불변 값 객체입니다. */
@Builder
public record ReservationSeatSnapshot(
        Long seatId, String section, String rowLabel, String seatNumber, String seatGradeName, int price) {

    private static final int MAX_SECTION_LENGTH = 50;
    private static final int MAX_ROW_LABEL_LENGTH = 20;
    private static final int MAX_SEAT_NUMBER_LENGTH = 20;
    private static final int MAX_SEAT_GRADE_NAME_LENGTH = 50;

    public ReservationSeatSnapshot {
        if (seatId == null) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "좌석 식별자는 필수입니다.");
        }
        section = validateText(section, MAX_SECTION_LENGTH, "좌석 구역");
        rowLabel = validateText(rowLabel, MAX_ROW_LABEL_LENGTH, "좌석 열");
        seatNumber = validateText(seatNumber, MAX_SEAT_NUMBER_LENGTH, "좌석 번호");
        seatGradeName = validateText(seatGradeName, MAX_SEAT_GRADE_NAME_LENGTH, "좌석 등급명");
        if (price <= 0) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "좌석 가격은 0보다 커야 합니다.");
        }
    }

    private static String validateText(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, fieldName + "은(는) 비어 있을 수 없습니다.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(
                    ReservationErrorCode.INVALID_INPUT, fieldName + "은(는) " + maxLength + "자를 초과할 수 없습니다.");
        }
        return trimmed;
    }
}
