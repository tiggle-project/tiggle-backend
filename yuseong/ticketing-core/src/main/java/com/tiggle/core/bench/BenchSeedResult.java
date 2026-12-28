package com.tiggle.core.bench;

import java.util.List;
import lombok.Builder;

/** 측정용 데이터 시딩 완료 후 콘솔 요약과 JSON 매니페스트로 출력할 집계 결과를 담는 불변 DTO입니다. */
@Builder
public record BenchSeedResult(
        BenchDistribution distribution,
        long eventId,
        long scheduleId,
        int buyerCount,
        long firstBuyerId,
        long lastBuyerId,
        Long soldHolderMemberId,
        int totalSeats,
        int availableSeats,
        int heldSeats,
        int soldSeats,
        int confirmedReservationCount,
        List<GradeSeatSummary> gradeSummaries,
        List<HotSeatTarget> hotAvailableSeats,
        long elapsedMillis) {

    public BenchSeedResult {
        gradeSummaries = gradeSummaries == null ? List.of() : List.copyOf(gradeSummaries);
        hotAvailableSeats = hotAvailableSeats == null ? List.of() : List.copyOf(hotAvailableSeats);
    }

    /** 등급별 좌석 배치와 상태 분포의 요약을 담는 불변 DTO입니다. */
    @Builder
    public record GradeSeatSummary(
            long gradeId, String name, int price, String section, int totalSeats, int availableSeats, int soldSeats) {}

    /** HOT 분포에서 동시 선점 대상으로 남긴 가용 좌석의 식별자와 좌표를 담는 불변 DTO입니다. */
    @Builder
    public record HotSeatTarget(
            long seatId, String section, String rowLabel, String seatNumber, String gradeName, int price) {}
}
