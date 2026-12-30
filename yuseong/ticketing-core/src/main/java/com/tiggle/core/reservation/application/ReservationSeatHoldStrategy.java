package com.tiggle.core.reservation.application;

/** 좌석 선점의 동시성 제어 전략을 설정으로 교체하기 위한 애플리케이션 계층의 전략 인터페이스입니다. */
public interface ReservationSeatHoldStrategy {

    /** 선택된 동시성 전략의 락이나 재시도 경계 안에서 좌석을 선점하고 예약을 생성합니다. */
    ReservationDetail createReservation(CreateReservationCommand command);
}
