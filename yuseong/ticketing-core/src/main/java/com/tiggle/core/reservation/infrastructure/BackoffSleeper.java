package com.tiggle.core.reservation.infrastructure;

/** 낙관적 락 재시도의 대기 동작을 단위 테스트에서 결정적으로 대체하기 위한 대기 인터페이스입니다. */
@FunctionalInterface
interface BackoffSleeper {

    void sleep(long millis) throws InterruptedException;
}
