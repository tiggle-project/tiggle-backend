package com.tiggle.core.reservation.application;

import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 내 예약 목록 조회 결과를 표현하는 애플리케이션 계층의 불변 요약 모델입니다. */
@Builder
public record ReservationSummary(
        Long id,
        Long scheduleId,
        ReservationStatus status,
        long totalAmount,
        long seatCount,
        Instant expiresAt,
        Instant confirmedAt,
        Instant expiredAt,
        Instant canceledAt,
        Instant createdAt) {

    public static ReservationSummary from(Reservation reservation, long seatCount) {
        Objects.requireNonNull(reservation, "reservation must not be null");
        return ReservationSummary.builder()
                .id(reservation.getId())
                .scheduleId(reservation.getScheduleId())
                .status(reservation.getStatus())
                .totalAmount(reservation.getTotalAmount())
                .seatCount(seatCount)
                .expiresAt(reservation.getExpiresAt())
                .confirmedAt(reservation.getConfirmedAt())
                .expiredAt(reservation.getExpiredAt())
                .canceledAt(reservation.getCanceledAt())
                .createdAt(reservation.getCreatedAt())
                .build();
    }
}
