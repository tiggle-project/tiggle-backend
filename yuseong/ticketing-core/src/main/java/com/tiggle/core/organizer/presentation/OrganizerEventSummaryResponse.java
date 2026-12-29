package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.OrganizerEventSummary;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/** 주최자 내 행사 목록 조회 응답 DTO입니다. */
@Builder
@Schema(description = "주최자 내 행사 및 회차별 판매 현황 요약 응답")
public record OrganizerEventSummaryResponse(
        @Schema(description = "행사 식별자", example = "1") Long id,

        @Schema(description = "행사 제목", example = "2026 티글 뮤직 페스티벌")
        String title,

        @Schema(description = "공연 장소", example = "올림픽공원 KSPO DOME")
        String venue,

        @Schema(description = "행사 카테고리", example = "CONCERT")
        EventCategory category,

        @Schema(description = "생성 시각 (UTC)", example = "2026-11-30T01:20:00Z")
        Instant createdAt,

        @Schema(description = "수정 시각 (UTC)", example = "2026-11-30T01:20:00Z")
        Instant updatedAt,

        @Schema(description = "공연 일시 오름차순 회차별 판매 현황 목록") List<ScheduleSalesResponse> schedules) {

    public OrganizerEventSummaryResponse {
        schedules = schedules == null ? List.of() : List.copyOf(schedules);
    }

    public static OrganizerEventSummaryResponse from(OrganizerEventSummary summary) {
        Objects.requireNonNull(summary, "summary must not be null");
        List<ScheduleSalesResponse> scheduleResponses =
                summary.schedules().stream().map(ScheduleSalesResponse::from).toList();
        return OrganizerEventSummaryResponse.builder()
                .id(summary.id())
                .title(summary.title())
                .venue(summary.venue())
                .category(summary.category())
                .createdAt(summary.createdAt())
                .updatedAt(summary.updatedAt())
                .schedules(scheduleResponses)
                .build();
    }

    /** 회차별 좌석 및 판매 현황 응답 항목입니다. */
    @Builder
    @Schema(description = "회차별 좌석 및 판매 현황")
    public record ScheduleSalesResponse(
            @Schema(description = "회차 식별자", example = "10") Long id,

            @Schema(description = "공연 일시 (UTC)", example = "2026-12-25T10:00:00Z")
            Instant performanceAt,

            @Schema(description = "예매 오픈 시각 (UTC)", example = "2026-12-20T01:00:00Z")
            Instant salesOpenAt,

            @Schema(description = "예매 마감 시각 (UTC)", example = "2026-12-25T09:00:00Z")
            Instant salesCloseAt,

            @Schema(description = "회차 상태", example = "SCHEDULED")
            ScheduleStatus status,

            @Schema(description = "총 좌석 수", example = "120") long totalSeatCount,
            @Schema(description = "선점 좌석 수", example = "12") long heldSeatCount,
            @Schema(description = "판매 좌석 수", example = "35") long soldSeatCount) {

        public static ScheduleSalesResponse from(OrganizerEventSummary.ScheduleSalesSummary summary) {
            Objects.requireNonNull(summary, "summary must not be null");
            return ScheduleSalesResponse.builder()
                    .id(summary.id())
                    .performanceAt(summary.performanceAt())
                    .salesOpenAt(summary.salesOpenAt())
                    .salesCloseAt(summary.salesCloseAt())
                    .status(summary.status())
                    .totalSeatCount(summary.totalSeatCount())
                    .heldSeatCount(summary.heldSeatCount())
                    .soldSeatCount(summary.soldSeatCount())
                    .build();
        }
    }
}
