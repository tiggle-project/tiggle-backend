package com.tiggle.core.reservation.application;

import java.time.Duration;

/** 예약 생성 시 적용하는 선점 유지 시간과 1회 최대 좌석 수 정책 포트입니다. */
public interface ReservationPolicy {

    Duration holdDuration();

    int maxSeatsPerReservation();
}
