package com.tiggle.core.reservation.application;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Builder;

/** 좌석 선점과 예약 생성 유스케이스에 전달하는 명령 객체입니다. */
@Builder
public record CreateReservationCommand(Long memberId, Long scheduleId, List<Long> seatIds) {

    public CreateReservationCommand {
        // null 원소를 포함한 잘못된 입력을 서비스에서 도메인 예외로 검증할 수 있게 읽기 전용 리스트로만 복사합니다.
        seatIds = seatIds == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(seatIds));
    }
}
