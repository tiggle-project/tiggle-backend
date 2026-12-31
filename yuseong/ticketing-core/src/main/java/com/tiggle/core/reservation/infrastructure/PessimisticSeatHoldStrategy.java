package com.tiggle.core.reservation.infrastructure;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.application.ReservationSeatHoldStrategy;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import java.sql.SQLException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Component;

/**
 * 좌석 행에 SELECT ... FOR UPDATE 비관적 쓰기 락과 트랜잭션 로컬 lock_timeout을 적용해
 * 동시 좌석 선점 요청을 직렬화하는 전략 구현체입니다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tiggle.concurrency", name = "strategy", havingValue = "pessimistic")
public class PessimisticSeatHoldStrategy implements ReservationSeatHoldStrategy {

    private static final String POSTGRES_LOCK_NOT_AVAILABLE_SQL_STATE = "55P03";
    private static final String POSTGRES_DEADLOCK_DETECTED_SQL_STATE = "40P01";

    private final ReservationCreationTxExecutor reservationCreationTxExecutor;
    private final ConcurrencyProperties concurrencyProperties;

    @Override
    public ReservationDetail createReservation(CreateReservationCommand command) {
        Duration lockTimeout = concurrencyProperties.pessimistic().lockTimeout();
        try {
            return reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, lockTimeout);
        } catch (RuntimeException ex) {
            if (isLockTimeout(ex)) {
                log.warn(
                        "비관적 락의 대기 시간이 초과되었습니다: scheduleId={}, seatIds={}, lockTimeoutMs={}",
                        command.scheduleId(),
                        command.seatIds(),
                        lockTimeout.toMillis());
                throw new BusinessException(ReservationErrorCode.SEAT_LOCK_TIMEOUT);
            }
            throw ex;
        }
    }

    private boolean isLockTimeout(Throwable throwable) {
        // 원인 체인의 PostgreSQL SQLState를 먼저 확인해 교착 상태(40P01)를 대기 시간 초과(55P03)로 오인하지 않도록 구분합니다.
        boolean matchedLockTimeoutType = false;
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                String sqlState = sqlException.getSQLState();
                if (POSTGRES_DEADLOCK_DETECTED_SQL_STATE.equals(sqlState)) {
                    return false;
                }
                if (POSTGRES_LOCK_NOT_AVAILABLE_SQL_STATE.equals(sqlState)) {
                    return true;
                }
            }
            if (current instanceof PessimisticLockingFailureException
                    || current instanceof QueryTimeoutException
                    || current instanceof LockTimeoutException
                    || current instanceof PessimisticLockException
                    || current instanceof jakarta.persistence.QueryTimeoutException) {
                matchedLockTimeoutType = true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return matchedLockTimeoutType;
    }
}
