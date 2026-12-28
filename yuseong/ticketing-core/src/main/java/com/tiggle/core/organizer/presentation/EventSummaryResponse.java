package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.EventSummary;
import com.tiggle.core.organizer.domain.EventCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 공개 행사 목록 조회 응답 DTO입니다. */
@Builder
@Schema(description = "공개 행사 목록 조회 응답 항목")
public record EventSummaryResponse(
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

        @Schema(
                description = "대표 썸네일 이미지 공개 URL (등록 이미지가 없으면 null)",
                example = "https://cdn.tiggle.test/events/1/poster.jpg")
        String thumbnailUrl,

        @Schema(description = "가장 빠른 회차 공연 일시 (UTC, 회차가 없으면 null)", example = "2026-12-25T10:00:00Z")
        Instant earliestPerformanceAt) {

    public static EventSummaryResponse from(EventSummary summary) {
        Objects.requireNonNull(summary, "summary must not be null");
        return EventSummaryResponse.builder()
                .id(summary.id())
                .title(summary.title())
                .venue(summary.venue())
                .category(summary.category())
                .createdAt(summary.createdAt())
                .updatedAt(summary.updatedAt())
                .thumbnailUrl(summary.thumbnailUrl())
                .earliestPerformanceAt(summary.earliestPerformanceAt())
                .build();
    }
}
