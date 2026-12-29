package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatStatus;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/** 회차 좌석 조회용 읽기 모델입니다. */
@Builder
public record ScheduleSeats(
        Long scheduleId,
        Long eventId,
        Instant performanceAt,
        Instant salesOpenAt,
        Instant salesCloseAt,
        ScheduleStatus status,
        List<SeatGradeSummary> grades,
        List<SeatSummary> seats) {

    public ScheduleSeats {
        grades = grades == null ? List.of() : List.copyOf(grades);
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    /** 회차 내 좌석 등급별 가격과 잔여석 요약 정보입니다. */
    @Builder
    public record SeatGradeSummary(Long id, String name, Integer price, long totalSeatCount, long availableSeatCount) {}

    /** 회차 내 개별 좌석의 좌표와 등급 참조 및 상태 정보입니다. */
    @Builder
    public record SeatSummary(
            Long id, Long seatGradeId, String section, String rowLabel, String seatNumber, SeatStatus status) {}
}
