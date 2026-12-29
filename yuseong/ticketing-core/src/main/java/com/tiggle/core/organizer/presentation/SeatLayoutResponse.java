package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.SeatLayoutSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Objects;

/** 회차 좌석 배치 일괄 교체 결과를 등급별 요약으로 반환하는 응답 DTO입니다. */
@Schema(description = "좌석 배치 일괄 교체 요약 응답")
public record SeatLayoutResponse(
        @Schema(description = "회차 식별자", example = "1") Long scheduleId,
        @Schema(description = "등록된 총 좌석 수", example = "120") int totalSeatCount,
        @Schema(description = "등급별 가격 및 배정 좌석 수 요약") List<SeatGradeSummaryResponse> grades) {

    public static SeatLayoutResponse from(SeatLayoutSummary summary) {
        Objects.requireNonNull(summary, "summary must not be null");
        List<SeatGradeSummaryResponse> gradeResponses = summary.grades().stream()
                .map(grade -> new SeatGradeSummaryResponse(grade.id(), grade.name(), grade.price(), grade.seatCount()))
                .toList();
        return new SeatLayoutResponse(summary.scheduleId(), summary.totalSeatCount(), gradeResponses);
    }

    /** 등급별 요약 응답 항목입니다. */
    @Schema(description = "좌석 등급 요약")
    public record SeatGradeSummaryResponse(
            @Schema(description = "좌석 등급 식별자", example = "10")
            Long id,

            @Schema(description = "등급명", example = "VIP") String name,

            @Schema(description = "가격 (원)", example = "150000")
            Integer price,

            @Schema(description = "해당 등급에 배정된 좌석 수", example = "40")
            int seatCount) {}
}
