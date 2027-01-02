package com.tiggle.core.reservation.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationStatus;
import jakarta.persistence.OptimisticLockException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class OptimisticSeatHoldStrategyTest {

    @Mock
    private ReservationCreationTxExecutor reservationCreationTxExecutor;

    @Test
    @DisplayName("낙관적 락 전략은 충돌이 없으면 DEFAULT 모드로 첫 시도에 즉시 성공하고 대기하지 않는다")
    void succeedsOnFirstAttemptWithoutBackoffWhenNoConflictOccurs() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(3, Duration.ofMillis(20), Duration.ofSeconds(1), recordedSleeps::add, () -> 0.5);
        CreateReservationCommand command = createCommand();
        ReservationDetail expected = createDetail();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willReturn(expected);

        ReservationDetail actual = strategy.createReservation(command);

        assertThat(actual).isEqualTo(expected);
        assertThat(recordedSleeps).isEmpty();
        verify(reservationCreationTxExecutor, times(1)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("낙관적 락 충돌이 3회 발생한 뒤 4번째 시도에서 성공하면 지수 백오프와 Equal Jitter 및 상한을 적용한다")
    void retriesWithCappedExponentialBackoffAndEqualJitterUntilSuccess() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(3, Duration.ofMillis(20), Duration.ofMillis(60), recordedSleeps::add, () -> 0.5);
        CreateReservationCommand command = createCommand();
        ReservationDetail expected = createDetail();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(new ObjectOptimisticLockingFailureException("Seat", 1001L))
                .willThrow(new RuntimeException("wrapped", new OptimisticLockException("stale version")))
                .willThrow(new ObjectOptimisticLockingFailureException("Seat", 1001L))
                .willReturn(expected);

        ReservationDetail actual = strategy.createReservation(command);

        assertThat(actual).isEqualTo(expected);
        // 기본 지연 20ms, 40ms, 60ms(상한 적용)에 random=0.5의 Equal Jitter([delay/2, delay])를 적용한 값입니다.
        assertThat(recordedSleeps).containsExactly(15L, 30L, 45L);
        verify(reservationCreationTxExecutor, times(4)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("낙관적 락 충돌이 최대 재시도 횟수를 모두 소진하면 RSV_SEAT_LOCK_CONFLICT 예외를 던진다")
    void throwsSeatLockConflictWhenMaxRetriesAreExhausted() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(3, Duration.ofMillis(20), Duration.ofSeconds(1), recordedSleeps::add, () -> 1.0);
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(new ObjectOptimisticLockingFailureException("Seat", 1001L));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.SEAT_LOCK_CONFLICT);

        assertThat(recordedSleeps).containsExactly(20L, 40L, 80L);
        verify(reservationCreationTxExecutor, times(4)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("최대 재시도 횟수가 0이면 첫 충돌에서 대기 없이 즉시 RSV_SEAT_LOCK_CONFLICT를 반환한다")
    void throwsSeatLockConflictImmediatelyWhenMaxRetriesIsZero() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(0, Duration.ofMillis(20), Duration.ofSeconds(1), recordedSleeps::add, () -> 0.5);
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(new ObjectOptimisticLockingFailureException("Seat", 1001L));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.SEAT_LOCK_CONFLICT);

        assertThat(recordedSleeps).isEmpty();
        verify(reservationCreationTxExecutor, times(1)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("비즈니스 예외는 재시도하지 않고 첫 시도에서 그대로 전파한다")
    void doesNotRetryBusinessException() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(3, Duration.ofMillis(20), Duration.ofSeconds(1), recordedSleeps::add, () -> 0.5);
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(new BusinessException(OrganizerErrorCode.SEAT_NOT_AVAILABLE));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);

        assertThat(recordedSleeps).isEmpty();
        verify(reservationCreationTxExecutor, times(1)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("교착 상태(SQLState 40P01) 예외는 낙관적 락 충돌로 오인해 재시도하지 않고 그대로 전파한다")
    void doesNotRetryDeadlockException() {
        List<Long> recordedSleeps = new ArrayList<>();
        OptimisticSeatHoldStrategy strategy =
                createStrategy(3, Duration.ofMillis(20), Duration.ofSeconds(1), recordedSleeps::add, () -> 0.5);
        CreateReservationCommand command = createCommand();
        CannotAcquireLockException deadlock =
                new CannotAcquireLockException("deadlock detected", new SQLException("deadlock", "40P01"));
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(deadlock);

        assertThatThrownBy(() -> strategy.createReservation(command)).isSameAs(deadlock);

        assertThat(recordedSleeps).isEmpty();
        verify(reservationCreationTxExecutor, times(1)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    @Test
    @DisplayName("백오프 대기 중 스레드가 인터럽트되면 인터럽트 플래그를 복구한 뒤 RSV_SEAT_LOCK_CONFLICT를 반환한다")
    void restoresInterruptFlagAndThrowsSeatLockConflictWhenInterruptedDuringBackoff() {
        OptimisticSeatHoldStrategy strategy = createStrategy(
                3,
                Duration.ofMillis(20),
                Duration.ofSeconds(1),
                millis -> {
                    throw new InterruptedException("interrupted during backoff");
                },
                () -> 0.5);
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.DEFAULT))
                .willThrow(new ObjectOptimisticLockingFailureException("Seat", 1001L));

        try {
            assertThatThrownBy(() -> strategy.createReservation(command))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ReservationErrorCode.SEAT_LOCK_CONFLICT);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            // 같은 테스트 스레드의 후속 실행에 영향을 주지 않기 위해 확인 직후 인터럽트 플래그를 정리합니다.
            Thread.interrupted();
        }

        verify(reservationCreationTxExecutor, times(1)).execute(command, SeatHoldLockMode.DEFAULT);
    }

    private OptimisticSeatHoldStrategy createStrategy(
            int maxRetries,
            Duration initialBackoff,
            Duration maxBackoff,
            BackoffSleeper sleeper,
            java.util.function.DoubleSupplier jitterRandomSupplier) {
        ConcurrencyProperties properties = new ConcurrencyProperties(
                ConcurrencyStrategy.OPTIMISTIC,
                null,
                new ConcurrencyProperties.Optimistic(maxRetries, initialBackoff, maxBackoff));
        return new OptimisticSeatHoldStrategy(reservationCreationTxExecutor, properties, sleeper, jitterRandomSupplier);
    }

    private static CreateReservationCommand createCommand() {
        return CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L))
                .build();
    }

    private static ReservationDetail createDetail() {
        return ReservationDetail.builder()
                .id(100L)
                .scheduleId(10L)
                .status(ReservationStatus.PENDING)
                .totalAmount(150_000L)
                .expiresAt(Instant.parse("2026-12-31T01:05:00Z"))
                .createdAt(Instant.parse("2026-12-31T01:00:00Z"))
                .seats(List.of())
                .build();
    }
}
