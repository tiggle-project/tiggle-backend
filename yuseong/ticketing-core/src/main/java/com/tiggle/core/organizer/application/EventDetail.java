package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/** 공개 행사 상세 조회용 읽기 모델입니다. */
@Builder
public record EventDetail(
        Long id,
        String title,
        String description,
        String venue,
        EventCategory category,
        Instant createdAt,
        Instant updatedAt,
        List<EventImageDetail> images,
        List<ScheduleDetail> schedules) {

    public EventDetail {
        images = images == null ? List.of() : List.copyOf(images);
        schedules = schedules == null ? List.of() : List.copyOf(schedules);
    }

    /** 공개 행사 이미지 URL 정보입니다. */
    public record EventImageDetail(Long id, String url) {}

    /** 공개 회차 및 등급별 좌석 요약 정보입니다. */
    @Builder
    public record ScheduleDetail(
            Long id,
            Instant performanceAt,
            Instant salesOpenAt,
            Instant salesCloseAt,
            ScheduleStatus status,
            long totalSeatCount,
            List<SeatGradeDetail> grades) {

        public ScheduleDetail {
            grades = grades == null ? List.of() : List.copyOf(grades);
        }
    }

    /** 회차 내 좌석 등급별 가격과 좌석 수 정보입니다. */
    public record SeatGradeDetail(Long id, String name, Integer price, long seatCount) {}
}
