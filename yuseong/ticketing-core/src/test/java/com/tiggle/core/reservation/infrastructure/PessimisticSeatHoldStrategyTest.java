package com.tiggle.core.reservation.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;

@ExtendWith(MockitoExtension.class)
class PessimisticSeatHoldStrategyTest {

    private static final Duration LOCK_TIMEOUT = Duration.ofSeconds(3);

    @Mock
    private ReservationCreationTxExecutor reservationCreationTxExecutor;

    private PessimisticSeatHoldStrategy strategy;

    @BeforeEach
    void setUp() {
        ConcurrencyProperties properties = new ConcurrencyProperties(
                ConcurrencyStrategy.PESSIMISTIC, new ConcurrencyProperties.Pessimistic(LOCK_TIMEOUT), null);
        strategy = new PessimisticSeatHoldStrategy(reservationCreationTxExecutor, properties);
    }

    @Test
    @DisplayName("비관적 락 전략은 PESSIMISTIC_WRITE 모드와 설정된 대기 시간으로 트랜잭션 실행기에 위임한다")
    void delegatesToTxExecutorWithPessimisticWriteAndConfiguredTimeout() {
        CreateReservationCommand command = createCommand();
        ReservationDetail expected = ReservationDetail.builder()
                .id(100L)
                .scheduleId(10L)
                .status(ReservationStatus.PENDING)
                .totalAmount(150_000L)
                .expiresAt(Instant.parse("2026-12-31T01:05:00Z"))
                .createdAt(Instant.parse("2026-12-31T01:00:00Z"))
                .seats(List.of())
                .build();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willReturn(expected);

        ReservationDetail actual = strategy.createReservation(command);

        assertThat(actual).isEqualTo(expected);
    }

    @Test
    @DisplayName("CannotAcquireLockException이 발생하면 RSV_SEAT_LOCK_TIMEOUT으로 변환한다")
    void translatesCannotAcquireLockExceptionToSeatLockTimeout() {
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willThrow(new CannotAcquireLockException("lock wait timeout"));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.SEAT_LOCK_TIMEOUT);
    }

    @Test
    @DisplayName("QueryTimeoutException이 발생하면 RSV_SEAT_LOCK_TIMEOUT으로 변환한다")
    void translatesQueryTimeoutExceptionToSeatLockTimeout() {
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willThrow(new QueryTimeoutException("query timeout"));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.SEAT_LOCK_TIMEOUT);
    }

    @Test
    @DisplayName("원인 체인에 PostgreSQL의 SQLState 55P03 예외가 들어 있으면 RSV_SEAT_LOCK_TIMEOUT으로 변환한다")
    void translatesSqlState55P03CauseToSeatLockTimeout() {
        CreateReservationCommand command = createCommand();
        SQLException pgLockTimeout = new SQLException("canceling statement due to lock timeout", "55P03");
        DataAccessResourceFailureException wrapped =
                new DataAccessResourceFailureException("wrapped lock timeout", pgLockTimeout);

        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willThrow(wrapped);

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.SEAT_LOCK_TIMEOUT);
    }

    @Test
    @DisplayName("비즈니스 예외는 타임아웃으로 변환하지 않고 그대로 전파한다")
    void preservesBusinessException() {
        CreateReservationCommand command = createCommand();
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willThrow(new BusinessException(OrganizerErrorCode.SEAT_NOT_AVAILABLE));

        assertThatThrownBy(() -> strategy.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
    }

    @Test
    @DisplayName("교착 상태(SQLState 40P01)를 감싼 락 획득 실패 예외는 타임아웃으로 오인하지 않고 그대로 전파한다")
    void preservesDeadlockExceptionWrappedAsLockFailure() {
        CreateReservationCommand command = createCommand();
        CannotAcquireLockException deadlock =
                new CannotAcquireLockException("deadlock detected", new SQLException("deadlock", "40P01"));
        given(reservationCreationTxExecutor.execute(command, SeatHoldLockMode.PESSIMISTIC_WRITE, LOCK_TIMEOUT))
                .willThrow(deadlock);

        assertThatThrownBy(() -> strategy.createReservation(command)).isSameAs(deadlock);
    }

    private static CreateReservationCommand createCommand() {
        return CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L))
                .build();
    }
}
