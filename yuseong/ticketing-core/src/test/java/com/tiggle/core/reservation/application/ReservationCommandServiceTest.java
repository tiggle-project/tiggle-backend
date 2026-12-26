package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ReservationCommandServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-26T12:00:00Z");

    @Mock
    private ScheduleSeatReservationPort scheduleSeatReservationPort;

    @Mock
    private ReservationRepository reservationRepository;

    private ReservationCommandService reservationCommandService;

    @BeforeEach
    void setUp() {
        ReservationPolicy policy = fixedPolicy(Duration.ofMinutes(5), 4);
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        reservationCommandService =
                new ReservationCommandService(scheduleSeatReservationPort, reservationRepository, policy, fixedClock);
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

        verify(scheduleSeatReservationPort).holdSeats(10L, List.of(1002L, 1001L), FIXED_NOW);
        verify(reservationRepository).save(any(Reservation.class));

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

        verifyNoInteractions(scheduleSeatReservationPort, reservationRepository);
    }

    @Test
    @DisplayName("정책에 설정된 1회 최대 좌석 수를 초과하면 선점 포트를 호출하지 않고 RSV_INVALID_INPUT 예외를 던진다")
    void rejectsSeatCountExceedingConfiguredPolicyLimitBeforeCallingOrganizerPort() {
        ReservationCommandService customPolicyService = new ReservationCommandService(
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

        verifyNoInteractions(scheduleSeatReservationPort, reservationRepository);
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
