package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 회차 등록 결과를 엔티티 노출 없이 프레젠테이션 계층으로 전달하는 불변 결과입니다. */
@Builder
public record ScheduleResult(
        Long id,
        Long eventId,
        Instant performanceAt,
        Instant salesOpenAt,
        Instant salesCloseAt,
        ScheduleStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static ScheduleResult from(EventSchedule schedule) {
        Objects.requireNonNull(schedule, "schedule must not be null");
        return ScheduleResult.builder()
                .id(schedule.getId())
                .eventId(schedule.getEventId())
                .performanceAt(schedule.getPerformanceAt())
                .salesOpenAt(schedule.getSalesOpenAt())
                .salesCloseAt(schedule.getSalesCloseAt())
                .status(schedule.getStatus())
                .createdAt(schedule.getCreatedAt())
                .updatedAt(schedule.getUpdatedAt())
                .build();
    }
}
