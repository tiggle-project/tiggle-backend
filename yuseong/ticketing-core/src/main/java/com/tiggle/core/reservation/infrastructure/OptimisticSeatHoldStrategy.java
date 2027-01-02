package com.tiggle.core.reservation.infrastructure;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.application.ReservationSeatHoldStrategy;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import jakarta.persistence.OptimisticLockException;
import java.sql.SQLException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * 좌석 엔티티의 @Version 낙관적 락과 지수 백오프 재시도를 적용해 동시 좌석 선점의 충돌을 제어하는 전략 구현체입니다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "tiggle.concurrency", name = "strategy", havingValue = "optimistic")
public class OptimisticSeatHoldStrategy implements ReservationSeatHoldStrategy {

    private static final String POSTGRES_DEADLOCK_DETECTED_SQL_STATE = "40P01";

    private final ReservationCreationTxExecutor reservationCreationTxExecutor;
    private final ConcurrencyProperties concurrencyProperties;
    private final BackoffSleeper backoffSleeper;
    private final DoubleSupplier jitterRandomSupplier;

    @Autowired
    public OptimisticSeatHoldStrategy(
            ReservationCreationTxExecutor reservationCreationTxExecutor, ConcurrencyProperties concurrencyProperties) {
        this(
                reservationCreationTxExecutor,
                concurrencyProperties,
                Thread::sleep,
                () -> ThreadLocalRandom.current().nextDouble());
    }

    OptimisticSeatHoldStrategy(
            ReservationCreationTxExecutor reservationCreationTxExecutor,
            ConcurrencyProperties concurrencyProperties,
            BackoffSleeper backoffSleeper,
            DoubleSupplier jitterRandomSupplier) {
        this.reservationCreationTxExecutor = reservationCreationTxExecutor;
        this.concurrencyProperties = concurrencyProperties;
        this.backoffSleeper = backoffSleeper;
        this.jitterRandomSupplier = jitterRandomSupplier;
    }

    @Override
    public ReservationDetail createReservation(CreateReservationCommand command) {
        ConcurrencyProperties.Optimistic optimistic = concurrencyProperties.optimistic();
        int maxRetries = optimistic.maxRetries();
        long initialBackoffMillis = optimistic.initialBackoff().toMillis();
        long maxBackoffMillis = optimistic.maxBackoff().toMillis();

        for (int attempt = 0; ; attempt++) {
            try {
                return reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT);
            } catch (RuntimeException ex) {
                if (!isOptimisticLockFailure(ex)) {
                    throw ex;
                }
                if (attempt >= maxRetries) {
                    log.warn(
                            "낙관적 락의 최대 재시도 횟수를 모두 소진했습니다: scheduleId={}, seatIds={}, attempts={}",
                            command.scheduleId(),
                            command.seatIds(),
                            attempt + 1);
                    throw new BusinessException(ReservationErrorCode.SEAT_LOCK_CONFLICT);
                }

                long sleepMillis = computeEqualJitterDelayMillis(initialBackoffMillis, maxBackoffMillis, attempt);
                log.debug(
                        "낙관적 락 충돌로 좌석 선점을 재시도합니다: scheduleId={}, seatIds={}, nextAttempt={}, sleepMillis={}",
                        command.scheduleId(),
                        command.seatIds(),
                        attempt + 2,
                        sleepMillis);
                sleepBeforeRetry(command, attempt + 1, sleepMillis);
            }
        }
    }

    private void sleepBeforeRetry(CreateReservationCommand command, int retryNumber, long sleepMillis) {
        try {
            backoffSleeper.sleep(sleepMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn(
                    "낙관적 락의 재시도 대기가 인터럽트되어 선점을 중단합니다: scheduleId={}, seatIds={}, retryNumber={}",
                    command.scheduleId(),
                    command.seatIds(),
                    retryNumber);
            throw new BusinessException(ReservationErrorCode.SEAT_LOCK_CONFLICT);
        }
    }

    private long computeEqualJitterDelayMillis(long initialBackoffMillis, long maxBackoffMillis, int attempt) {
        // 재시도 횟수가 커져도 long 오버플로가 나지 않도록 상한 포화 연산으로 기본 지연을 계산합니다.
        long delay = initialBackoffMillis;
        for (int step = 0; step < attempt && delay < maxBackoffMillis; step++) {
            if (delay > maxBackoffMillis / 2L) {
                delay = maxBackoffMillis;
                break;
            }
            delay *= 2L;
        }
        long cappedDelay = Math.min(delay, maxBackoffMillis);
        long halfDelay = cappedDelay / 2L;
        double randomFactor = Math.clamp(jitterRandomSupplier.getAsDouble(), 0.0, 1.0);
        return halfDelay + Math.round((cappedDelay - halfDelay) * randomFactor);
    }

    private boolean isOptimisticLockFailure(Throwable throwable) {
        // 교착 상태(40P01)를 낙관적 락 충돌로 오인해 재시도하지 않도록 SQLState를 함께 검사합니다.
        boolean matchedOptimisticType = false;
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && POSTGRES_DEADLOCK_DETECTED_SQL_STATE.equals(sqlException.getSQLState())) {
                return false;
            }
            if (current instanceof OptimisticLockingFailureException || current instanceof OptimisticLockException) {
                matchedOptimisticType = true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return matchedOptimisticType;
    }
}
