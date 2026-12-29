package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.EventDetail;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/** 공개 행사 상세 조회 응답 DTO입니다. */
@Builder
@Schema(description = "공개 행사 상세 조회 응답")
public record EventDetailResponse(
        @Schema(description = "행사 식별자", example = "1") Long id,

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
        Instant updatedAt,

        @Schema(description = "등록된 행사 이미지 목록 (id 오름차순)") List<EventImageResponse> images,

        @Schema(description = "공연 일시 오름차순 회차 및 등급별 좌석 요약 목록")
        List<ScheduleDetailResponse> schedules) {

    public EventDetailResponse {
        images = images == null ? List.of() : List.copyOf(images);
        schedules = schedules == null ? List.of() : List.copyOf(schedules);
    }

    public static EventDetailResponse from(EventDetail detail) {
        Objects.requireNonNull(detail, "detail must not be null");
        List<EventImageResponse> imageResponses =
                detail.images().stream().map(EventImageResponse::from).toList();
        List<ScheduleDetailResponse> scheduleResponses =
                detail.schedules().stream().map(ScheduleDetailResponse::from).toList();
        return EventDetailResponse.builder()
                .id(detail.id())
                .title(detail.title())
                .description(detail.description())
                .venue(detail.venue())
                .category(detail.category())
                .createdAt(detail.createdAt())
                .updatedAt(detail.updatedAt())
                .images(imageResponses)
                .schedules(scheduleResponses)
                .build();
    }

    /** 공개 행사 이미지 응답 항목입니다. */
    @Schema(description = "공개 행사 이미지 정보")
    public record EventImageResponse(
            @Schema(description = "이미지 식별자", example = "1") Long id,

            @Schema(description = "이미지 공개 URL", example = "https://cdn.tiggle.test/events/1/poster.jpg")
            String url) {

        public static EventImageResponse from(EventDetail.EventImageDetail detail) {
            Objects.requireNonNull(detail, "detail must not be null");
            return new EventImageResponse(detail.id(), detail.url());
        }
    }

    /** 공개 회차 및 등급별 좌석 요약 응답 항목입니다. */
    @Builder
    @Schema(description = "회차 및 등급별 좌석 요약 정보")
    public record ScheduleDetailResponse(
            @Schema(description = "회차 식별자", example = "10") Long id,

            @Schema(description = "공연 일시 (UTC)", example = "2026-12-25T10:00:00Z")
            Instant performanceAt,

            @Schema(description = "예매 오픈 시각 (UTC)", example = "2026-12-20T01:00:00Z")
            Instant salesOpenAt,

            @Schema(description = "예매 마감 시각 (UTC)", example = "2026-12-25T09:00:00Z")
            Instant salesCloseAt,

            @Schema(description = "회차 상태", example = "SCHEDULED")
            ScheduleStatus status,

            @Schema(description = "회차 총 좌석 수", example = "120")
            long totalSeatCount,

            @Schema(description = "좌석 등급별 가격과 좌석 수 목록") List<SeatGradeDetailResponse> grades) {

        public ScheduleDetailResponse {
            grades = grades == null ? List.of() : List.copyOf(grades);
        }

        public static ScheduleDetailResponse from(EventDetail.ScheduleDetail detail) {
            Objects.requireNonNull(detail, "detail must not be null");
            List<SeatGradeDetailResponse> gradeResponses =
                    detail.grades().stream().map(SeatGradeDetailResponse::from).toList();
            return ScheduleDetailResponse.builder()
                    .id(detail.id())
                    .performanceAt(detail.performanceAt())
                    .salesOpenAt(detail.salesOpenAt())
                    .salesCloseAt(detail.salesCloseAt())
                    .status(detail.status())
                    .totalSeatCount(detail.totalSeatCount())
                    .grades(gradeResponses)
                    .build();
        }
    }

    /** 회차 내 좌석 등급별 가격과 좌석 수 응답 항목입니다. */
    @Schema(description = "좌석 등급별 가격과 좌석 수")
    public record SeatGradeDetailResponse(
            @Schema(description = "등급 식별자", example = "100") Long id,
            @Schema(description = "등급 이름", example = "VIP") String name,

            @Schema(description = "등급 가격 (원)", example = "150000")
            Integer price,

            @Schema(description = "등급 좌석 수", example = "40") long seatCount) {

        public static SeatGradeDetailResponse from(EventDetail.SeatGradeDetail detail) {
            Objects.requireNonNull(detail, "detail must not be null");
            return new SeatGradeDetailResponse(detail.id(), detail.name(), detail.price(), detail.seatCount());
        }
    }
}
