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
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "event_schedules")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventSchedule extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "performance_at", nullable = false)
    private Instant performanceAt;

    @Column(name = "sales_open_at", nullable = false)
    private Instant salesOpenAt;

    @Column(name = "sales_close_at", nullable = false)
    private Instant salesCloseAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ScheduleStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder
    private EventSchedule(Long eventId, Instant performanceAt, Instant salesOpenAt, Instant salesCloseAt, Instant now) {
        this.eventId = Objects.requireNonNull(eventId, "eventId must not be null");
        validateTimeOrder(performanceAt, salesOpenAt, salesCloseAt, now);
        this.performanceAt = performanceAt;
        this.salesOpenAt = salesOpenAt;
        this.salesCloseAt = salesCloseAt;
        this.status = ScheduleStatus.SCHEDULED;
    }

    public void open() {
        if (this.status != ScheduleStatus.SCHEDULED) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_STATUS_TRANSITION);
        }
        this.status = ScheduleStatus.OPEN;
    }

    public void close() {
        // 스케줄러 지연으로 오픈과 마감 시각이 모두 지난 회차를 정상 마감하기 위해 SCHEDULED 상태에서 곧바로 CLOSED로 전환하는 것을 허용합니다.
        if (this.status == ScheduleStatus.CLOSED) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_STATUS_TRANSITION);
        }
        this.status = ScheduleStatus.CLOSED;
    }

    public void validateSeatLayoutModifiable() {
        if (this.status != ScheduleStatus.SCHEDULED) {
            throw new BusinessException(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);
        }
    }

    private static void validateTimeOrder(
            Instant performanceAt, Instant salesOpenAt, Instant salesCloseAt, Instant now) {
        if (performanceAt == null || salesOpenAt == null || salesCloseAt == null || now == null) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_TIME);
        }
        if (!salesOpenAt.isAfter(now)) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_TIME, "예매 오픈 시각은 현재 시각 이후여야 합니다.");
        }
        if (!salesCloseAt.isAfter(salesOpenAt)) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_TIME, "예매 마감 시각은 예매 오픈 시각 이후여야 합니다.");
        }
        if (salesCloseAt.isAfter(performanceAt)) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SCHEDULE_TIME, "예매 마감 시각은 공연 일시 이전이거나 같아야 합니다.");
        }
    }
}
