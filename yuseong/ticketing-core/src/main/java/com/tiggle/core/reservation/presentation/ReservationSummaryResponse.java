package com.tiggle.core.reservation.presentation;

import com.tiggle.core.reservation.application.ReservationSummary;
import com.tiggle.core.reservation.domain.ReservationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 내 예약 목록 조회의 개별 예약 항목 응답 DTO입니다. */
@Builder
@Schema(description = "내 예약 목록 항목 응답")
public record ReservationSummaryResponse(
        @Schema(description = "예약 식별자", example = "100") Long id,

        @Schema(description = "회차 식별자", example = "10") Long scheduleId,

        @Schema(description = "예약 상태", example = "PENDING") ReservationStatus status,

        @Schema(description = "총 결제 금액 (원)", example = "300000")
        long totalAmount,

        @Schema(description = "예약 좌석 수", example = "2") long seatCount,

        @Schema(description = "결제 마감 시각 (UTC)", example = "2026-12-26T12:35:00Z")
        Instant expiresAt,

        @Schema(description = "결제 확정 시각 (UTC, 미확정 시 null)", example = "null", nullable = true)
        Instant confirmedAt,

        @Schema(description = "선점 만료 시각 (UTC, 미만료 시 null)", example = "null", nullable = true)
        Instant expiredAt,

        @Schema(description = "예약 취소 시각 (UTC, 미취소 시 null)", example = "null", nullable = true)
        Instant canceledAt,

        @Schema(description = "예약 생성 시각 (UTC)", example = "2026-12-26T12:30:00Z")
        Instant createdAt) {

    public static ReservationSummaryResponse from(ReservationSummary summary) {
        Objects.requireNonNull(summary, "summary must not be null");
        return ReservationSummaryResponse.builder()
                .id(summary.id())
                .scheduleId(summary.scheduleId())
                .status(summary.status())
                .totalAmount(summary.totalAmount())
                .seatCount(summary.seatCount())
                .expiresAt(summary.expiresAt())
                .confirmedAt(summary.confirmedAt())
                .expiredAt(summary.expiredAt())
                .canceledAt(summary.canceledAt())
                .createdAt(summary.createdAt())
                .build();
    }
}
