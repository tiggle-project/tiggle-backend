package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "seat_grades")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SeatGrade extends BaseTimeEntity {

    public static final int MAX_NAME_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "schedule_id", nullable = false)
    private Long scheduleId;

    @Column(name = "name", nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(name = "price", nullable = false)
    private Integer price;

    @Builder
    private SeatGrade(Long scheduleId, String name, Integer price) {
        this.scheduleId = Objects.requireNonNull(scheduleId, "scheduleId must not be null");
        this.name = normalizeName(name);
        this.price = validatePrice(price);
    }

    public static String normalizeName(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급명은 비어 있을 수 없습니다.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급명은 " + MAX_NAME_LENGTH + "자를 초과할 수 없습니다.");
        }
        return trimmed;
    }

    public static Integer validatePrice(Integer value) {
        if (value == null || value <= 0) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 가격은 1원 이상이어야 합니다.");
        }
        return value;
    }
}
