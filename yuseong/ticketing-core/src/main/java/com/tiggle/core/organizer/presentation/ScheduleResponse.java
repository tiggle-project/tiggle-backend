package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import lombok.Builder;

/** 회차 정보를 반환하는 응답 DTO입니다. */
@Builder
@Schema(description = "회차 응답")
public record ScheduleResponse(
        @Schema(description = "회차 식별자", example = "1") Long id,
        @Schema(description = "행사 식별자", example = "10") Long eventId,

        @Schema(description = "공연 일시 (UTC)", example = "2027-01-15T10:00:00Z")
        Instant performanceAt,

        @Schema(description = "예매 오픈 시각 (UTC)", example = "2027-01-01T10:00:00Z")
        Instant salesOpenAt,

        @Schema(description = "예매 마감 시각 (UTC)", example = "2027-01-15T09:00:00Z")
        Instant salesCloseAt,

        @Schema(description = "회차 상태", example = "SCHEDULED")
        ScheduleStatus status,

        @Schema(description = "생성 시각 (UTC)") Instant createdAt,
        @Schema(description = "수정 시각 (UTC)") Instant updatedAt) {

    public static ScheduleResponse from(EventSchedule schedule) {
        return ScheduleResponse.builder()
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
