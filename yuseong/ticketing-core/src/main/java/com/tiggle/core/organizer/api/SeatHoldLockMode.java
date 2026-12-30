package com.tiggle.core.organizer.api;

/** 예약 도메인이 좌석을 선점할 때 요청하는 잠금 방식을 정의하는 열거형입니다. */
public enum SeatHoldLockMode {
    NO_LOCK,
    DEFAULT,
    PESSIMISTIC_WRITE
}
