package com.tiggle.core.organizer.api;

import java.time.Instant;
import java.util.List;

/** 예약 도메인이 회차의 좌석 선점과 해제를 요청할 때 사용하는 공개 창구 인터페이스입니다. */
public interface ScheduleSeatReservationPort {

    /** 회차 예매 가능 여부와 좌석 소속을 검증한 뒤 요청 좌석을 HELD로 전환하고 좌표 사전순 스냅샷 목록을 반환합니다. */
    List<HeldSeatSnapshot> holdSeats(Long scheduleId, List<Long> seatIds, Instant now);

    /** 회차에 속한 선점 좌석의 상태를 AVAILABLE로 복귀시킵니다. */
    void releaseSeats(Long scheduleId, List<Long> seatIds);
}
