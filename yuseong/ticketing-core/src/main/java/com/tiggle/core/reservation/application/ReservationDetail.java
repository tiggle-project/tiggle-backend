package com.tiggle.core.reservation.application;

import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationSeat;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/** 예약 생성, 상세 조회, 취소 결과를 표현하는 애플리케이션 계층의 불변 상세 모델입니다. */
@Builder
public record ReservationDetail(
        Long id,
        Long scheduleId,
        ReservationStatus status,
        long totalAmount,
        Instant expiresAt,
        Instant confirmedAt,
        Instant expiredAt,
        Instant canceledAt,
        Instant createdAt,
        List<ReservationSeatDetail> seats) {

    public ReservationDetail {
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    public static ReservationDetail from(Reservation reservation) {
        Objects.requireNonNull(reservation, "reservation must not be null");
        List<ReservationSeatDetail> seatDetails =
                reservation.getSeats().stream().map(ReservationSeatDetail::from).toList();
        return ReservationDetail.builder()
                .id(reservation.getId())
                .scheduleId(reservation.getScheduleId())
                .status(reservation.getStatus())
                .totalAmount(reservation.getTotalAmount())
                .expiresAt(reservation.getExpiresAt())
                .confirmedAt(reservation.getConfirmedAt())
                .expiredAt(reservation.getExpiredAt())
                .canceledAt(reservation.getCanceledAt())
                .createdAt(reservation.getCreatedAt())
                .seats(seatDetails)
                .build();
    }

    /** 예약에 포함된 개별 좌석 스냅샷의 상세 모델입니다. */
    @Builder
    public record ReservationSeatDetail(
            Long seatId, String section, String rowLabel, String seatNumber, String seatGradeName, int price) {

        public static ReservationSeatDetail from(ReservationSeat seat) {
            Objects.requireNonNull(seat, "seat must not be null");
            return ReservationSeatDetail.builder()
                    .seatId(seat.getSeatId())
                    .section(seat.getSection())
                    .rowLabel(seat.getRowLabel())
                    .seatNumber(seat.getSeatNumber())
                    .seatGradeName(seat.getSeatGradeName())
                    .price(seat.getPrice())
                    .build();
        }
    }
}
