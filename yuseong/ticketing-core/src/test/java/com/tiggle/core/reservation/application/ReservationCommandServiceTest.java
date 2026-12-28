package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.auth.api.ActiveMemberLockPort;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ReservationCommandServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-26T12:00:00Z");

    @Mock
    private ActiveMemberLockPort activeMemberLockPort;

    @Mock
    private ScheduleSeatReservationPort scheduleSeatReservationPort;

    @Mock
    private ReservationRepository reservationRepository;

    private ReservationCommandService reservationCommandService;

    @BeforeEach
    void setUp() {
        ReservationPolicy policy = fixedPolicy(Duration.ofMinutes(5), 4);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        reservationCommandService = new ReservationCommandService(
                activeMemberLockPort, scheduleSeatReservationPort, reservationRepository, policy, fixedClock);
    }

    @Test
    @DisplayName("예매 가능한 회차의 좌석을 선택하면 선점 포트를 호출하고 PENDING 예약과 만료 시각, 좌석 스냅샷을 저장한다")
    void createsPendingReservationWithHeldSeatsAndConfiguredExpiry() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1002L, 1001L))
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

        given(scheduleSeatReservationPort.holdSeats(10L, List.of(1002L, 1001L), FIXED_NOW))
                .willReturn(heldSeats);
        given(reservationRepository.save(any(Reservation.class))).willAnswer(invocation -> {
            Reservation reservation = invocation.getArgument(0);
            ReflectionTestUtils.setField(reservation, "id", 100L);
            ReflectionTestUtils.setField(reservation, "createdAt", FIXED_NOW);
            return reservation;
        });

        ReservationDetail detail = reservationCommandService.createReservation(command);

        InOrder inOrder = inOrder(activeMemberLockPort, scheduleSeatReservationPort, reservationRepository);
        inOrder.verify(activeMemberLockPort).lockActiveMember(1L);
        inOrder.verify(scheduleSeatReservationPort).holdSeats(10L, List.of(1002L, 1001L), FIXED_NOW);
        inOrder.verify(reservationRepository).save(any(Reservation.class));

        assertThat(detail.id()).isEqualTo(100L);
        assertThat(detail.scheduleId()).isEqualTo(10L);
        assertThat(detail.status()).isEqualTo(ReservationStatus.PENDING);
        assertThat(detail.totalAmount()).isEqualTo(260000L);
        assertThat(detail.expiresAt()).isEqualTo(FIXED_NOW.plusSeconds(300));
        assertThat(detail.confirmedAt()).isNull();
        assertThat(detail.expiredAt()).isNull();
        assertThat(detail.canceledAt()).isNull();
        assertThat(detail.createdAt()).isEqualTo(FIXED_NOW);
        assertThat(detail.seats())
                .containsExactly(
                        ReservationDetail.ReservationSeatDetail.builder()
                                .seatId(1001L)
                                .section("A")
                                .rowLabel("1")
                                .seatNumber("1")
                                .seatGradeName("VIP")
                                .price(150000)
                                .build(),
                        ReservationDetail.ReservationSeatDetail.builder()
                                .seatId(1002L)
                                .section("A")
                                .rowLabel("1")
                                .seatNumber("2")
                                .seatGradeName("R")
                                .price(110000)
                                .build());
    }

    @Test
    @DisplayName("좌석 목록이 비어 있거나 null 원소가 포함되면 선점 포트를 호출하지 않고 RSV_INVALID_INPUT 예외를 던진다")
    void rejectsEmptyOrNullElementSeatIdsBeforeCallingOrganizerPort() {
        CreateReservationCommand emptyCommand = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of())
                .build();
        CreateReservationCommand nullElementCommand = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(Arrays.asList(1001L, null))
                .build();

        assertThatThrownBy(() -> reservationCommandService.createReservation(emptyCommand))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> reservationCommandService.createReservation(nullElementCommand))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        verifyNoInteractions(activeMemberLockPort, scheduleSeatReservationPort, reservationRepository);
    }

    @Test
    @DisplayName("정책에 설정된 1회 최대 좌석 수를 초과하면 선점 포트를 호출하지 않고 RSV_INVALID_INPUT 예외를 던진다")
    void rejectsSeatCountExceedingConfiguredPolicyLimitBeforeCallingOrganizerPort() {
        ReservationCommandService customPolicyService = new ReservationCommandService(
                activeMemberLockPort,
                scheduleSeatReservationPort,
                reservationRepository,
                fixedPolicy(Duration.ofMinutes(5), 2),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1002L, 1003L))
                .build();

        assertThatThrownBy(() -> customPolicyService.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        verifyNoInteractions(activeMemberLockPort, scheduleSeatReservationPort, reservationRepository);
    }

    @Test
    @DisplayName("중복된 좌석 식별자가 포함되면 선점 포트를 호출하지 않고 RSV_INVALID_INPUT 예외를 던진다")
    void rejectsDuplicateSeatIdsBeforeCallingOrganizerPort() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1001L))
                .build();

        assertThatThrownBy(() -> reservationCommandService.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        verifyNoInteractions(activeMemberLockPort, scheduleSeatReservationPort, reservationRepository);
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

        assertThatThrownBy(() -> reservationCommandService.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);

        verifyNoInteractions(scheduleSeatReservationPort, reservationRepository);
    }

    @Test
    @DisplayName("선점 포트에서 이미 선점된 좌석이나 예매 불가 회차 예외가 발생하면 예약을 저장하지 않고 그대로 전파한다")
    void propagatesOrganizerPortFailureWithoutSavingReservation() {
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(1L)
                .scheduleId(10L)
                .seatIds(List.of(1001L, 1002L))
                .build();

        given(scheduleSeatReservationPort.holdSeats(10L, List.of(1001L, 1002L), FIXED_NOW))
                .willThrow(new BusinessException(OrganizerErrorCode.SEAT_NOT_AVAILABLE));

        assertThatThrownBy(() -> reservationCommandService.createReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);

        verifyNoInteractions(reservationRepository);
    }

    @Test
    @DisplayName("본인의 PENDING 예약을 취소하면 CANCELED로 전이하고 좌석 해제 포트를 호출한 뒤 상세 정보를 반환한다")
    void cancelsOwnPendingReservationAndReleasesSeats() {
        Reservation reservation =
                createReservation(100L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        given(reservationRepository.findWithSeatsById(100L)).willReturn(Optional.of(reservation));

        CancelReservationCommand command = CancelReservationCommand.builder()
                .memberId(1L)
                .reservationId(100L)
                .build();

        ReservationDetail detail = reservationCommandService.cancelReservation(command);

        verify(scheduleSeatReservationPort).releaseSeats(10L, List.of(1001L, 1002L));
        assertThat(detail.id()).isEqualTo(100L);
        assertThat(detail.scheduleId()).isEqualTo(10L);
        assertThat(detail.status()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(detail.canceledAt()).isEqualTo(FIXED_NOW);
        assertThat(detail.confirmedAt()).isNull();
        assertThat(detail.expiredAt()).isNull();
        assertThat(detail.seats()).hasSize(2);
    }

    @Test
    @DisplayName("결제 마감 시각이 지난 PENDING 예약도 수동 취소해 좌석을 해제할 수 있다")
    void cancelsExpiredPendingReservationAndReleasesSeats() {
        Reservation reservation =
                createReservation(101L, 1L, 10L, FIXED_NOW.minusSeconds(600), FIXED_NOW.minusSeconds(300));
        given(reservationRepository.findWithSeatsById(101L)).willReturn(Optional.of(reservation));

        CancelReservationCommand command = CancelReservationCommand.builder()
                .memberId(1L)
                .reservationId(101L)
                .build();

        ReservationDetail detail = reservationCommandService.cancelReservation(command);

        verify(scheduleSeatReservationPort).releaseSeats(10L, List.of(1001L, 1002L));
        assertThat(detail.status()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(detail.canceledAt()).isEqualTo(FIXED_NOW);
    }

    @Test
    @DisplayName("취소 요청의 회원 또는 예약 식별자가 비어 있으면 저장소와 포트를 호출하지 않고 RSV_INVALID_INPUT을 던진다")
    void rejectsNullMemberOrReservationIdOnCancel() {
        CancelReservationCommand nullMember = CancelReservationCommand.builder()
                .memberId(null)
                .reservationId(100L)
                .build();
        CancelReservationCommand nullReservation = CancelReservationCommand.builder()
                .memberId(1L)
                .reservationId(null)
                .build();

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(nullMember))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(nullReservation))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        verifyNoInteractions(reservationRepository, scheduleSeatReservationPort);
    }

    @Test
    @DisplayName("존재하지 않는 예약을 취소하려 하면 좌석 해제 포트를 호출하지 않고 RSV_NOT_FOUND를 던진다")
    void throwsNotFoundWhenCancelingMissingReservation() {
        given(reservationRepository.findWithSeatsById(999L)).willReturn(Optional.empty());

        CancelReservationCommand command = CancelReservationCommand.builder()
                .memberId(1L)
                .reservationId(999L)
                .build();

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.RESERVATION_NOT_FOUND);

        verifyNoInteractions(scheduleSeatReservationPort);
    }

    @Test
    @DisplayName("타인의 예약은 PENDING이나 CONFIRMED 상태와 무관하게 상태 검증보다 소유자 검증(RSV_ACCESS_DENIED)을 먼저 적용한다")
    void prioritizesOwnershipCheckOverStatusCheckWhenCancelingOtherMembersReservation() {
        Reservation pendingReservation =
                createReservation(100L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        Reservation confirmedReservation =
                createReservation(101L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        confirmedReservation.confirm(FIXED_NOW.minusSeconds(30));

        given(reservationRepository.findWithSeatsById(100L)).willReturn(Optional.of(pendingReservation));
        given(reservationRepository.findWithSeatsById(101L)).willReturn(Optional.of(confirmedReservation));

        CancelReservationCommand pendingCommand = CancelReservationCommand.builder()
                .memberId(2L)
                .reservationId(100L)
                .build();
        CancelReservationCommand confirmedCommand = CancelReservationCommand.builder()
                .memberId(2L)
                .reservationId(101L)
                .build();

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(pendingCommand))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACCESS_DENIED);

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(confirmedCommand))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACCESS_DENIED);

        verifyNoInteractions(scheduleSeatReservationPort);
    }

    @Test
    @DisplayName("CANCELED, EXPIRED, CONFIRMED 상태의 예약을 취소하려 하면 좌석 해제 포트를 호출하지 않고 RSV_CANCEL_NOT_ALLOWED를 던진다")
    void rejectsCancelWhenReservationIsNotPending() {
        Reservation canceled = createReservation(201L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        canceled.cancel(FIXED_NOW.minusSeconds(10));

        Reservation expired =
                createReservation(202L, 1L, 10L, FIXED_NOW.minusSeconds(600), FIXED_NOW.minusSeconds(300));
        expired.expire(FIXED_NOW.minusSeconds(300));

        Reservation confirmed =
                createReservation(203L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        confirmed.confirm(FIXED_NOW.minusSeconds(30));

        given(reservationRepository.findWithSeatsById(201L)).willReturn(Optional.of(canceled));
        given(reservationRepository.findWithSeatsById(202L)).willReturn(Optional.of(expired));
        given(reservationRepository.findWithSeatsById(203L)).willReturn(Optional.of(confirmed));

        for (Long reservationId : List.of(201L, 202L, 203L)) {
            CancelReservationCommand command = CancelReservationCommand.builder()
                    .memberId(1L)
                    .reservationId(reservationId)
                    .build();
            assertThatThrownBy(() -> reservationCommandService.cancelReservation(command))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode")
                    .isEqualTo(ReservationErrorCode.CANCEL_NOT_ALLOWED);
        }

        verifyNoInteractions(scheduleSeatReservationPort);
    }

    @Test
    @DisplayName("좌석 해제 포트에서 상태 전이 예외가 발생하면 그대로 전파한다")
    void propagatesSeatReleaseExceptionOnCancel() {
        Reservation reservation =
                createReservation(300L, 1L, 10L, FIXED_NOW.minusSeconds(60), FIXED_NOW.plusSeconds(240));
        given(reservationRepository.findWithSeatsById(300L)).willReturn(Optional.of(reservation));
        willThrow(new BusinessException(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION))
                .given(scheduleSeatReservationPort)
                .releaseSeats(10L, List.of(1001L, 1002L));

        CancelReservationCommand command = CancelReservationCommand.builder()
                .memberId(1L)
                .reservationId(300L)
                .build();

        assertThatThrownBy(() -> reservationCommandService.cancelReservation(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION);
    }

    private static Reservation createReservation(
            Long reservationId, Long memberId, Long scheduleId, Instant createdAt, Instant expiresAt) {
        Reservation reservation = Reservation.builder()
                .memberId(memberId)
                .scheduleId(scheduleId)
                .seatSnapshots(List.of(
                        ReservationSeatSnapshot.builder()
                                .seatId(1001L)
                                .section("A")
                                .rowLabel("1")
                                .seatNumber("1")
                                .seatGradeName("VIP")
                                .price(150000)
                                .build(),
                        ReservationSeatSnapshot.builder()
                                .seatId(1002L)
                                .section("A")
                                .rowLabel("1")
                                .seatNumber("2")
                                .seatGradeName("R")
                                .price(110000)
                                .build()))
                .now(createdAt)
                .expiresAt(expiresAt)
                .maxSeats(4)
                .build();
        ReflectionTestUtils.setField(reservation, "id", reservationId);
        ReflectionTestUtils.setField(reservation, "createdAt", createdAt);
        return reservation;
    }

    private static ReservationPolicy fixedPolicy(Duration holdDuration, int maxSeats) {
        return new ReservationPolicy() {
            @Override
            public Duration holdDuration() {
                return holdDuration;
            }

            @Override
            public int maxSeatsPerReservation() {
                return maxSeats;
            }
        };
    }
}
