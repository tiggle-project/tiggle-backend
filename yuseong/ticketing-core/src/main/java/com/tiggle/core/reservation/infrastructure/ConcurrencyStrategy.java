package com.tiggle.core.reservation.infrastructure;

/** 설정으로 교체할 수 있는 좌석 선점의 동시성 제어 전략을 정의하는 열거형입니다. */
public enum ConcurrencyStrategy {
    NONE,
    PESSIMISTIC,
    OPTIMISTIC,
    REDISSON
}
