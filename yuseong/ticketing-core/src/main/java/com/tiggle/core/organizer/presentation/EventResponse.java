package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 행사 등록 및 수정 응답 본문을 표현하는 DTO입니다. */
@Builder
@Schema(description = "행사 등록 및 수정 응답")
public record EventResponse(
        @Schema(description = "행사 식별자", example = "1") Long id,

        @Schema(description = "주최자 회원 식별자", example = "10") Long organizerId,

        @Schema(description = "행사 제목", example = "2026 티글 뮤직 페스티벌")
        String title,

        @Schema(description = "행사 상세 설명", example = "연말 대표 라이브 콘서트입니다.")
        String description,

        @Schema(description = "공연 장소", example = "올림픽공원 KSPO DOME")
        String venue,

        @Schema(description = "행사 카테고리", example = "CONCERT")
        EventCategory category,

        @Schema(description = "생성 시각 (UTC)", example = "2026-11-30T01:20:00Z")
        Instant createdAt,

        @Schema(description = "수정 시각 (UTC)", example = "2026-11-30T01:20:00Z")
        Instant updatedAt) {

    public static EventResponse from(Event event) {
        Objects.requireNonNull(event, "event must not be null");
        return EventResponse.builder()
                .id(event.getId())
                .organizerId(event.getOrganizerId())
                .title(event.getTitle())
                .description(event.getDescription())
                .venue(event.getVenue())
                .category(event.getCategory())
                .createdAt(event.getCreatedAt())
                .updatedAt(event.getUpdatedAt())
                .build();
    }
}
