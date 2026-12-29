package com.tiggle.core.reservation.presentation;

import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.domain.ReservationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/** 예약 생성, 상세 조회, 취소 응답 본문을 표현하는 공용 DTO입니다. */
@Builder
@Schema(description = "예약 상세 응답")
public record ReservationDetailResponse(
        @Schema(description = "예약 식별자", example = "100") Long id,

        @Schema(description = "회차 식별자", example = "10") Long scheduleId,

        @Schema(description = "예약 상태", example = "PENDING") ReservationStatus status,

        @Schema(description = "총 결제 금액 (원)", example = "300000")
        long totalAmount,

        @Schema(description = "결제 마감 시각 (UTC)", example = "2026-12-26T12:35:00Z")
        Instant expiresAt,

        @Schema(description = "결제 확정 시각 (UTC, 미확정 시 null)", example = "null", nullable = true)
        Instant confirmedAt,

        @Schema(description = "선점 만료 시각 (UTC, 미만료 시 null)", example = "null", nullable = true)
        Instant expiredAt,

        @Schema(description = "예약 취소 시각 (UTC, 미취소 시 null)", example = "null", nullable = true)
        Instant canceledAt,

        @Schema(description = "예약 생성 시각 (UTC)", example = "2026-12-26T12:30:00Z")
        Instant createdAt,

        @Schema(description = "예매 시점 좌석 스냅샷 목록 (좌표 사전순)") List<ReservationSeatResponse> seats) {

    public ReservationDetailResponse {
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    public static ReservationDetailResponse from(ReservationDetail detail) {
        Objects.requireNonNull(detail, "detail must not be null");
        List<ReservationSeatResponse> seatResponses =
                detail.seats().stream().map(ReservationSeatResponse::from).toList();
        return ReservationDetailResponse.builder()
                .id(detail.id())
                .scheduleId(detail.scheduleId())
                .status(detail.status())
                .totalAmount(detail.totalAmount())
                .expiresAt(detail.expiresAt())
                .confirmedAt(detail.confirmedAt())
                .expiredAt(detail.expiredAt())
                .canceledAt(detail.canceledAt())
                .createdAt(detail.createdAt())
                .seats(seatResponses)
                .build();
    }

    /** 예약에 포함된 개별 좌석 스냅샷 응답 항목입니다. */
    @Builder
    @Schema(description = "예약 좌석 스냅샷 정보")
    public record ReservationSeatResponse(
            @Schema(description = "좌석 식별자", example = "1001")
            Long seatId,

            @Schema(description = "구역", example = "A") String section,
            @Schema(description = "열", example = "1") String rowLabel,
            @Schema(description = "좌석 번호", example = "1") String seatNumber,

            @Schema(description = "예매 시점 좌석 등급명", example = "VIP")
            String seatGradeName,

            @Schema(description = "예매 시점 좌석 단가 (원)", example = "150000")
            int price) {

        public static ReservationSeatResponse from(ReservationDetail.ReservationSeatDetail detail) {
            Objects.requireNonNull(detail, "detail must not be null");
            return ReservationSeatResponse.builder()
                    .seatId(detail.seatId())
                    .section(detail.section())
                    .rowLabel(detail.rowLabel())
                    .seatNumber(detail.seatNumber())
                    .seatGradeName(detail.seatGradeName())
                    .price(detail.price())
                    .build();
        }
    }
}
