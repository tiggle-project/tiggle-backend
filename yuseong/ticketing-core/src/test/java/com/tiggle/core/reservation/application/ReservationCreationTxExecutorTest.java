package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.auth.api.ActiveMemberLockPort;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ReservationCreationTxExecutorTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-26T12:00:00Z");

    @Mock
    private ActiveMemberLockPort activeMemberLockPort;

    @Mock
    private ScheduleSeatReservationPort scheduleSeatReservationPort;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    private ReservationCreationTxExecutor reservationCreationTxExecutor;

    @BeforeEach
    void setUp() {
        ReservationPolicy policy = new ReservationPolicy() {
            @Override
            public Duration holdDuration() {
                return Duration.ofMinutes(5);
            }

            @Override
            public int maxSeatsPerReservation() {
                return 4;
            }
        };
        reservationCreationTxExecutor = new ReservationCreationTxExecutor(
                activeMemberLockPort,
                scheduleSeatReservationPort,
                reservationRepository,
                policy,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                jdbcTemplate);
    }

    @Test
    @DisplayName("예약 트랜잭션 실행기는 회원 행 잠금 후 지정된 잠금 모드로 좌석을 선점하고 PENDING 예약을 저장한다")
    void locksMemberHoldsSeatsWithRequestedLockModeAndSavesReservation() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1002L, 1001L))
                .build();
        HoldSeatsCommand expectedHoldCommand = HoldSeatsCommand.builder()
                .scheduleId(10L)
                .seatIds(List.of(1002L, 1001L))
                .requestedAt(FIXED_NOW)
                .lockMode(SeatHoldLockMode.NO_LOCK)
                .build();
        List<HeldSeatSnapshot> heldSeats = List.of(
                HeldSeatSnapshot.builder()
                        .seatId(1001L)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber("1")
                        .seatGradeName("VIP")
                        .price(150000)
                        .build(),
                HeldSeatSnapshot.builder()
                        .seatId(1002L)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber("2")
                        .seatGradeName("R")
                        .price(110000)
                        .build());

        given(scheduleSeatReservationPort.holdSeats(expectedHoldCommand)).willReturn(heldSeats);
        given(reservationRepository.save(any(Reservation.class))).willAnswer(invocation -> {
            Reservation reservation = invocation.getArgument(0);
            ReflectionTestUtils.setField(reservation, "id", 100L);
            ReflectionTestUtils.setField(reservation, "createdAt", FIXED_NOW);
            return reservation;
        });

        ReservationDetail detail = reservationCreationTxExecutor.execute(command, SeatHoldLockMode.NO_LOCK);

        InOrder inOrder = inOrder(activeMemberLockPort, scheduleSeatReservationPort, reservationRepository);
        inOrder.verify(activeMemberLockPort).lockActiveMember(1L);
        inOrder.verify(scheduleSeatReservationPort).holdSeats(expectedHoldCommand);
        inOrder.verify(reservationRepository).save(any(Reservation.class));

        assertThat(detail.id()).isEqualTo(100L);
        assertThat(detail.scheduleId()).isEqualTo(10L);
        assertThat(detail.status()).isEqualTo(ReservationStatus.PENDING);
        assertThat(detail.totalAmount()).isEqualTo(260000L);
        assertThat(detail.expiresAt()).isEqualTo(FIXED_NOW.plusSeconds(300));
        assertThat(detail.createdAt()).isEqualTo(FIXED_NOW);
        assertThat(detail.seats()).hasSize(2);
    }

    @Test
    @DisplayName("회원 행 잠금 중 탈퇴 예외가 발생하면 좌석 선점 포트와 예약 저장소를 호출하지 않고 그대로 전파한다")
    void propagatesMemberLockFailureBeforeHoldingSeats() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1002L))
                .build();

        willThrow(new BusinessException(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN))
                .given(activeMemberLockPort)
                .lockActiveMember(1L);

        assertThatThrownBy(() -> reservationCreationTxExecutor.execute(command, SeatHoldLockMode.NO_LOCK))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);

        verifyNoInteractions(scheduleSeatReservationPort, reservationRepository);
    }

    @Test
    @DisplayName("좌석 선점 포트에서 이미 선점된 좌석 예외가 발생하면 예약을 저장하지 않고 그대로 전파한다")
    void propagatesOrganizerPortFailureWithoutSavingReservation() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1002L))
                .build();
        HoldSeatsCommand expectedHoldCommand = HoldSeatsCommand.builder()
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1002L))
                .requestedAt(FIXED_NOW)
                .lockMode(SeatHoldLockMode.NO_LOCK)
                .build();

        given(scheduleSeatReservationPort.holdSeats(expectedHoldCommand))
                .willThrow(new BusinessException(OrganizerErrorCode.SEAT_NOT_AVAILABLE));

        assertThatThrownBy(() -> reservationCreationTxExecutor.execute(command, SeatHoldLockMode.NO_LOCK))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);

        verifyNoInteractions(reservationRepository);
    }

    @Test
    @DisplayName("락 대기 시간을 지정하면 회원 행을 잠근 직후 트랜잭션 로컬 lock_timeout을 설정하고 좌석을 선점한다")
    void appliesTransactionLocalLockTimeoutAfterMemberLockAndBeforeHoldingSeats() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L))
                .build();
        HoldSeatsCommand expectedHoldCommand = HoldSeatsCommand.builder()
                .scheduleId(10L)
                .seatIds(List.of(1001L))
                .requestedAt(FIXED_NOW)
                .lockMode(SeatHoldLockMode.PESSIMISTIC_WRITE)
                .build();
        List<HeldSeatSnapshot> heldSeats = List.of(HeldSeatSnapshot.builder()
                .seatId(1001L)
                .section("A")
                .rowLabel("1")
                .seatNumber("1")
                .seatGradeName("VIP")
                .price(150000)
                .build());

        given(scheduleSeatReservationPort.holdSeats(expectedHoldCommand)).willReturn(heldSeats);
        given(reservationRepository.save(any(Reservation.class))).willAnswer(invocation -> {
            Reservation reservation = invocation.getArgument(0);
            ReflectionTestUtils.setField(reservation, "id", 101L);
            ReflectionTestUtils.setField(reservation, "createdAt", FIXED_NOW);
            return reservation;
        });

        ReservationDetail detail = reservationCreationTxExecutor.execute(
                command, SeatHoldLockMode.PESSIMISTIC_WRITE, Duration.ofSeconds(3));

        InOrder inOrder =
                inOrder(activeMemberLockPort, jdbcTemplate, scheduleSeatReservationPort, reservationRepository);
        inOrder.verify(activeMemberLockPort).lockActiveMember(1L);
        inOrder.verify(jdbcTemplate)
                .queryForObject("SELECT set_config('lock_timeout', ?, true)", String.class, "3000ms");
        inOrder.verify(scheduleSeatReservationPort).holdSeats(expectedHoldCommand);
        inOrder.verify(reservationRepository).save(any(Reservation.class));
        assertThat(detail.id()).isEqualTo(101L);
    }

    @Test
    @DisplayName("1ms 미만의 락 대기 시간을 전달하면 즉시 IllegalArgumentException을 던진다")
    void rejectsLockTimeoutLessThanOneMillisecond() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L))
                .build();

        assertThatThrownBy(() -> reservationCreationTxExecutor.execute(
                        command, SeatHoldLockMode.PESSIMISTIC_WRITE, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(activeMemberLockPort, jdbcTemplate, scheduleSeatReservationPort, reservationRepository);
    }
}
