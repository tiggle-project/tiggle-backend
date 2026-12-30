package com.tiggle.core.organizer.api;

import java.util.List;

/** 예약 도메인이 회차의 좌석 선점과 해제를 요청할 때 사용하는 공개 창구 인터페이스입니다. */
public interface ScheduleSeatReservationPort {

    /** 회차의 예매 가능 여부와 좌석의 소속을 검증하기 위해 요청된 잠금 모드로 좌석을 선점하고 좌표 순 스냅샷을 반환합니다. */
    List<HeldSeatSnapshot> holdSeats(HoldSeatsCommand command);

    /** 회차에 속한 선점 좌석의 상태를 복구하기 위해 좌석의 상태를 AVAILABLE로 전환합니다. */
    void releaseSeats(Long scheduleId, List<Long> seatIds);
}
