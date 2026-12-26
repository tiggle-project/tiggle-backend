package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/** 주최자 내 행사 목록 조회용 읽기 모델입니다. */
@Builder
public record OrganizerEventSummary(
        Long id,
        String title,
        String venue,
        EventCategory category,
        Instant createdAt,
        Instant updatedAt,
        List<ScheduleSalesSummary> schedules) {

    public OrganizerEventSummary {
        schedules = schedules == null ? List.of() : List.copyOf(schedules);
    }

    /** 회차별 좌석 및 판매 현황 요약입니다. */
    @Builder
    public record ScheduleSalesSummary(
            Long id,
            Instant performanceAt,
            Instant salesOpenAt,
            Instant salesCloseAt,
            ScheduleStatus status,
            long totalSeatCount,
            long heldSeatCount,
            long soldSeatCount) {}
}
