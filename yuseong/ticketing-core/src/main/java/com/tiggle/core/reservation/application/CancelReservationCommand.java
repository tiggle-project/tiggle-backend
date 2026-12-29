package com.tiggle.core.reservation.application;

import lombok.Builder;

/** 구매자의 결제 전 예약 취소 유스케이스에 전달하는 명령 객체입니다. */
@Builder
public record CancelReservationCommand(Long memberId, Long reservationId) {}
