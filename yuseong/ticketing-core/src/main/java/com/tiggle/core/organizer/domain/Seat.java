package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "seats")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Seat extends BaseTimeEntity {

    public static final int MAX_SECTION_LENGTH = 50;
    public static final int MAX_ROW_LABEL_LENGTH = 20;
    public static final int MAX_SEAT_NUMBER_LENGTH = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "schedule_id", nullable = false)
    private Long scheduleId;

    @Column(name = "seat_grade_id", nullable = false)
    private Long seatGradeId;

    @Column(name = "section", nullable = false, length = MAX_SECTION_LENGTH)
    private String section;

    @Column(name = "row_label", nullable = false, length = MAX_ROW_LABEL_LENGTH)
    private String rowLabel;

    @Column(name = "seat_number", nullable = false, length = MAX_SEAT_NUMBER_LENGTH)
    private String seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SeatStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder
    private Seat(Long scheduleId, Long seatGradeId, String section, String rowLabel, String seatNumber) {
        this.scheduleId = Objects.requireNonNull(scheduleId, "scheduleId must not be null");
        this.seatGradeId = Objects.requireNonNull(seatGradeId, "seatGradeId must not be null");
        this.section = normalizeSection(section);
        this.rowLabel = normalizeRowLabel(rowLabel);
        this.seatNumber = normalizeSeatNumber(seatNumber);
        this.status = SeatStatus.AVAILABLE;
    }

    /** 비버전 업데이트 경로에서도 엔티티의 필드를 수정하지 않고 선점 가능 여부만 검증하기 위해 AVAILABLE 상태를 확인합니다. */
    public void validateAvailableForHold() {
        if (this.status != SeatStatus.AVAILABLE) {
            throw new BusinessException(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
        }
    }

    /** 선점 가능한 좌석만 점유하도록 AVAILABLE 상태인지 확인하고 HELD로 전환합니다. */
    public void hold() {
        validateAvailableForHold();
        this.status = SeatStatus.HELD;
    }

    /** 선점된 좌석만 해제되도록 HELD 상태인지 확인하고 AVAILABLE로 복귀합니다. */
    public void release() {
        if (this.status != SeatStatus.HELD) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION);
        }
        this.status = SeatStatus.AVAILABLE;
    }

    public static String normalizeSection(String value) {
        return validateCoordinate(value, MAX_SECTION_LENGTH, "구역");
    }

    public static String normalizeRowLabel(String value) {
        return validateCoordinate(value, MAX_ROW_LABEL_LENGTH, "열");
    }

    public static String normalizeSeatNumber(String value) {
        return validateCoordinate(value, MAX_SEAT_NUMBER_LENGTH, "좌석 번호");
    }

    private static String validateCoordinate(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_INPUT, fieldName + "은(는) 비어 있을 수 없습니다.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_INPUT, fieldName + "은(는) " + maxLength + "자를 초과할 수 없습니다.");
        }
        return trimmed;
    }
}
