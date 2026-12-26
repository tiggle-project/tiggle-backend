package com.tiggle.core.organizer.api;

import lombok.Builder;

/** 좌석 선점 결과로 예약 도메인에 전달하는 좌석 좌표와 등급 및 가격 스냅샷입니다. */
@Builder
public record HeldSeatSnapshot(
        Long seatId, String section, String rowLabel, String seatNumber, String seatGradeName, int price) {}
