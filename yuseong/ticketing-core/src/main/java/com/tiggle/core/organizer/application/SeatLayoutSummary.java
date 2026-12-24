package com.tiggle.core.organizer.application;

import java.util.List;

/** 좌석 배치 일괄 교체 완료 후 등급별 요약 결과를 전달하는 애플리케이션 결과입니다. */
public record SeatLayoutSummary(Long scheduleId, int totalSeatCount, List<GradeSummary> grades) {

    public SeatLayoutSummary {
        grades = grades == null ? List.of() : List.copyOf(grades);
    }

    /** 등급별 가격과 배정 좌석 수 요약입니다. */
    public record GradeSummary(Long id, String name, Integer price, int seatCount) {}
}
