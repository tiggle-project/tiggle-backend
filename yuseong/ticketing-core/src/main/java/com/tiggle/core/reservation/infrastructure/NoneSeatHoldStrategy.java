package com.tiggle.core.reservation.infrastructure;

import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.application.ReservationSeatHoldStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 초과 판매의 기준선 재현과 성능 비교를 위해 별도의 동시성 제어 없이
 * NO_LOCK 모드로 좌석 선점 트랜잭션을 실행하는 전략 구현체입니다.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tiggle.concurrency", name = "strategy", havingValue = "none")
public class NoneSeatHoldStrategy implements ReservationSeatHoldStrategy {

    private final ReservationCreationTxExecutor reservationCreationTxExecutor;

    @Override
    public ReservationDetail createReservation(CreateReservationCommand command) {
        return reservationCreationTxExecutor.execute(command, SeatHoldLockMode.NO_LOCK);
    }
}
