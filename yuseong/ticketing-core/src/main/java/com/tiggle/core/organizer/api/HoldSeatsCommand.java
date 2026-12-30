package com.tiggle.core.organizer.api;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Builder;

/** 예약 도메인이 회차의 좌석 선점을 요청할 때 전달하는 명령 객체입니다. */
@Builder
public record HoldSeatsCommand(Long scheduleId, List<Long> seatIds, Instant requestedAt, SeatHoldLockMode lockMode) {

    public HoldSeatsCommand {
        // null 원소를 포함한 잘못된 입력을 서비스에서 도메인 예외로 검증할 수 있게 읽기 전용 리스트로만 복사합니다.
        seatIds = seatIds == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(seatIds));
    }
}
