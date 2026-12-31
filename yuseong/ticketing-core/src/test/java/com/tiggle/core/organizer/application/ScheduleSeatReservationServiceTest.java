package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ScheduleSeatReservationServiceTest {

    private static final Instant BASE_NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private SeatGradeRepository seatGradeRepository;

    private ScheduleSeatReservationService scheduleSeatReservationService;

    @BeforeEach
    void setUp() {
        scheduleSeatReservationService =
                new ScheduleSeatReservationService(eventScheduleRepository, seatRepository, seatGradeRepository);
    }

    @Test
    @DisplayName("예매 오픈 시각이 도래한 SCHEDULED 회차의 AVAILABLE 좌석을 선점하면 HELD로 전환되고 좌표 순 스냅샷을 반환한다")
    void holdsSeatsForBookableScheduledSessionAndReturnsOrderedSnapshots() {
        EventSchedule dueOpenSchedule = createSchedule(10L, BASE_NOW, BASE_NOW.plusSeconds(3600));
        Seat seatA1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat seatB2 = createSeat(1002L, 10L, 101L, "B", "2", "1", SeatStatus.AVAILABLE);
        SeatGrade vip = createSeatGrade(100L, 10L, "VIP", 150000);
        SeatGrade rGrade = createSeatGrade(101L, 10L, "R", 110000);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(dueOpenSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1002L, 1001L)))
                .willReturn(List.of(seatA1, seatB2));
        given(seatGradeRepository.findAllById(Set.of(100L, 101L))).willReturn(List.of(vip, rGrade));

        List<HeldSeatSnapshot> snapshots = scheduleSeatReservationService.holdSeats(
                holdCommand(10L, List.of(1002L, 1001L), BASE_NOW, SeatHoldLockMode.DEFAULT));

        assertThat(seatA1.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(seatB2.getStatus()).isEqualTo(SeatStatus.HELD);
        verify(seatRepository, never()).markSeatsHeldWithoutVersionCheck(any(), any(), any());
        assertThat(snapshots)
                .containsExactly(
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
                                .section("B")
                                .rowLabel("2")
                                .seatNumber("1")
                                .seatGradeName("R")
                                .price(110000)
                                .build());
    }

    @Test
    @DisplayName("NO_LOCK 모드에서는 엔티티 상태를 수정하지 않고 비버전 JPQL 업데이트를 호출해 좌표 순 스냅샷을 반환한다")
    void holdsSeatsWithNoLockUsingNonVersionBulkUpdateWithoutMutatingEntities() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        Seat seatA1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat seatB2 = createSeat(1002L, 10L, 101L, "B", "2", "1", SeatStatus.AVAILABLE);
        SeatGrade vip = createSeatGrade(100L, 10L, "VIP", 150000);
        SeatGrade rGrade = createSeatGrade(101L, 10L, "R", 110000);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1002L, 1001L)))
                .willReturn(List.of(seatA1, seatB2));
        given(seatRepository.markSeatsHeldWithoutVersionCheck(10L, List.of(1002L, 1001L), BASE_NOW))
                .willReturn(2);
        given(seatGradeRepository.findAllById(Set.of(100L, 101L))).willReturn(List.of(vip, rGrade));

        List<HeldSeatSnapshot> snapshots = scheduleSeatReservationService.holdSeats(
                holdCommand(10L, List.of(1002L, 1001L), BASE_NOW, SeatHoldLockMode.NO_LOCK));

        assertThat(seatA1.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(seatB2.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        verify(seatRepository).markSeatsHeldWithoutVersionCheck(10L, List.of(1002L, 1001L), BASE_NOW);
        assertThat(snapshots)
                .extracting(HeldSeatSnapshot::seatId, HeldSeatSnapshot::section, HeldSeatSnapshot::rowLabel)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1001L, "A", "1"),
                        org.assertj.core.groups.Tuple.tuple(1002L, "B", "2"));
    }

    @Test
    @DisplayName("NO_LOCK 모드에서 선점 불가 좌석이 포함되면 비버전 JPQL 업데이트를 실행하지 않고 SEAT_NOT_AVAILABLE 예외를 던진다")
    void rejectsNoLockHoldBeforeBulkUpdateWhenAnySeatIsNotAvailable() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        Seat availableSeat = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat heldSeat = createSeat(1002L, 10L, 100L, "A", "1", "2", SeatStatus.HELD);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 1002L)))
                .willReturn(List.of(availableSeat, heldSeat));

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(
                        holdCommand(10L, List.of(1001L, 1002L), BASE_NOW, SeatHoldLockMode.NO_LOCK)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);

        verify(seatRepository, never()).markSeatsHeldWithoutVersionCheck(any(), any(), any());
        verifyNoInteractions(seatGradeRepository);
    }

    @Test
    @DisplayName("NO_LOCK 모드의 비버전 JPQL 업데이트가 요청 좌석 수와 다른 행 수를 갱신하면 IllegalStateException을 던진다")
    void throwsWhenNoLockBulkUpdateCountDoesNotMatchRequestedSeats() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        Seat seatA1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat seatB2 = createSeat(1002L, 10L, 101L, "B", "2", "1", SeatStatus.AVAILABLE);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 1002L)))
                .willReturn(List.of(seatA1, seatB2));
        given(seatRepository.markSeatsHeldWithoutVersionCheck(10L, List.of(1001L, 1002L), BASE_NOW))
                .willReturn(1);

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(
                        holdCommand(10L, List.of(1001L, 1002L), BASE_NOW, SeatHoldLockMode.NO_LOCK)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expected=2, actual=1");

        verifyNoInteractions(seatGradeRepository);
    }

    @Test
    @DisplayName("PESSIMISTIC_WRITE 모드에서는 식별자 오름차순으로 잠금 조회하되 응답 스냅샷은 좌표 순으로 정렬해 반환한다")
    void holdsSeatsWithPessimisticWriteOrderedByIdAndReturnsCoordinateSortedSnapshots() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        // 식별자 순서(1001: B-2-1, 1002: A-1-1)가 좌표 순서와 반대여도 응답은 좌표 순(A-1-1 -> B-2-1)으로 반환되어야 합니다.
        Seat seatB2 = createSeat(1001L, 10L, 101L, "B", "2", "1", SeatStatus.AVAILABLE);
        Seat seatA1 = createSeat(1002L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        SeatGrade vip = createSeatGrade(100L, 10L, "VIP", 150000);
        SeatGrade rGrade = createSeatGrade(101L, 10L, "R", 110000);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderByIdAscForUpdate(10L, List.of(1002L, 1001L)))
                .willReturn(List.of(seatB2, seatA1));
        given(seatGradeRepository.findAllById(Set.of(100L, 101L))).willReturn(List.of(vip, rGrade));

        List<HeldSeatSnapshot> snapshots = scheduleSeatReservationService.holdSeats(
                holdCommand(10L, List.of(1002L, 1001L), BASE_NOW, SeatHoldLockMode.PESSIMISTIC_WRITE));

        assertThat(seatA1.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(seatB2.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(snapshots)
                .extracting(HeldSeatSnapshot::seatId, HeldSeatSnapshot::section, HeldSeatSnapshot::rowLabel)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1002L, "A", "1"),
                        org.assertj.core.groups.Tuple.tuple(1001L, "B", "2"));
    }

    @Test
    @DisplayName("존재하지 않는 회차의 좌석을 선점하려 하면 SCHEDULE_NOT_FOUND 예외를 던진다")
    void rejectsHoldWhenScheduleDoesNotExist() {
        given(eventScheduleRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(holdCommand(999L, List.of(1001L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_FOUND);

        verifyNoInteractions(seatRepository, seatGradeRepository);
    }

    @Test
    @DisplayName("예매 오픈 시각 이전 회차의 좌석을 선점하려 하면 SCHEDULE_NOT_BOOKABLE 예외를 던진다")
    void rejectsHoldBeforeSalesOpenAt() {
        EventSchedule futureSchedule = createSchedule(10L, BASE_NOW.plusSeconds(60), BASE_NOW.plusSeconds(3600));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(futureSchedule));

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(1001L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_BOOKABLE);

        verifyNoInteractions(seatRepository, seatGradeRepository);
    }

    @Test
    @DisplayName("예매 마감 시각이 도래했거나 CLOSED 상태인 회차의 좌석을 선점하려 하면 SCHEDULE_NOT_BOOKABLE 예외를 던진다")
    void rejectsHoldWhenScheduleIsClosedOrPastCloseTime() {
        EventSchedule closedSchedule = createSchedule(10L, BASE_NOW.minusSeconds(3600), BASE_NOW.plusSeconds(3600));
        closedSchedule.close();
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(closedSchedule));

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(1001L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_BOOKABLE);

        EventSchedule dueClosedSchedule = createSchedule(11L, BASE_NOW.minusSeconds(3600), BASE_NOW);
        given(eventScheduleRepository.findById(11L)).willReturn(Optional.of(dueClosedSchedule));

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(holdCommand(11L, List.of(1001L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_BOOKABLE);

        verifyNoInteractions(seatRepository, seatGradeRepository);
    }

    @Test
    @DisplayName("해당 회차에 속하지 않거나 존재하지 않는 좌석이 포함되면 INVALID_SEAT_SELECTION 예외를 던진다")
    void rejectsHoldWhenSeatDoesNotBelongToSchedule() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        Seat seatA1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 9999L)))
                .willReturn(List.of(seatA1));

        assertThatThrownBy(() ->
                        scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(1001L, 9999L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_SELECTION);

        assertThat(seatA1.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        verifyNoInteractions(seatGradeRepository);
    }

    @Test
    @DisplayName("선점 요청 좌석 목록이 비어 있거나 null 또는 중복 좌석이 포함되면 INVALID_SEAT_SELECTION 예외를 던진다")
    void rejectsHoldWhenSeatIdsInputIsInvalid() {
        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_SELECTION);

        assertThatThrownBy(() -> scheduleSeatReservationService.holdSeats(
                        holdCommand(10L, Arrays.asList(1001L, null), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_SELECTION);

        assertThatThrownBy(() ->
                        scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(1001L, 1001L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_SELECTION);

        verifyNoInteractions(eventScheduleRepository, seatRepository, seatGradeRepository);
    }

    @Test
    @DisplayName("요청 좌석 중 하나라도 이미 HELD이거나 SOLD이면 SEAT_NOT_AVAILABLE 예외를 던지고 등급 조회를 생략한다")
    void rejectsHoldWhenAnySeatIsNotAvailable() {
        EventSchedule openSchedule = createSchedule(10L, BASE_NOW.minusSeconds(60), BASE_NOW.plusSeconds(3600));
        Seat availableSeat = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat heldSeat = createSeat(1002L, 10L, 100L, "A", "1", "2", SeatStatus.HELD);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(openSchedule));
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 1002L)))
                .willReturn(List.of(availableSeat, heldSeat));

        assertThatThrownBy(() ->
                        scheduleSeatReservationService.holdSeats(holdCommand(10L, List.of(1001L, 1002L), BASE_NOW)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);

        verifyNoInteractions(seatGradeRepository);
    }

    @Test
    @DisplayName("회차에 속한 HELD 좌석들을 해제하면 모두 AVAILABLE 상태로 복귀한다")
    void releasesHeldSeatsOfSchedule() {
        Seat held1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.HELD);
        Seat held2 = createSeat(1002L, 10L, 100L, "A", "1", "2", SeatStatus.HELD);

        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 1002L)))
                .willReturn(List.of(held1, held2));

        scheduleSeatReservationService.releaseSeats(10L, List.of(1001L, 1002L));

        assertThat(held1.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(held2.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    @DisplayName("해제 요청에 해당 회차 소속이 아닌 좌석이 포함되면 INVALID_SEAT_SELECTION 예외를 던진다")
    void rejectsReleaseWhenSeatDoesNotBelongToSchedule() {
        Seat held1 = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.HELD);
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(
                        10L, List.of(1001L, 9999L)))
                .willReturn(List.of(held1));

        assertThatThrownBy(() -> scheduleSeatReservationService.releaseSeats(10L, List.of(1001L, 9999L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_SELECTION);

        assertThat(held1.getStatus()).isEqualTo(SeatStatus.HELD);
    }

    @Test
    @DisplayName("해제 요청 좌석 중 HELD 상태가 아닌 좌석이 포함되면 INVALID_SEAT_STATUS_TRANSITION 예외를 던진다")
    void rejectsReleaseWhenAnySeatIsNotHeld() {
        Seat availableSeat = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        given(seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(10L, List.of(1001L)))
                .willReturn(List.of(availableSeat));

        assertThatThrownBy(() -> scheduleSeatReservationService.releaseSeats(10L, List.of(1001L)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION);
    }

    private static HoldSeatsCommand holdCommand(Long scheduleId, List<Long> seatIds, Instant requestedAt) {
        return holdCommand(scheduleId, seatIds, requestedAt, SeatHoldLockMode.DEFAULT);
    }

    private static HoldSeatsCommand holdCommand(
            Long scheduleId, List<Long> seatIds, Instant requestedAt, SeatHoldLockMode lockMode) {
        return HoldSeatsCommand.builder()
                .scheduleId(scheduleId)
                .seatIds(seatIds)
                .requestedAt(requestedAt)
                .lockMode(lockMode)
                .build();
    }

    private EventSchedule createSchedule(Long id, Instant salesOpenAt, Instant salesCloseAt) {
        EventSchedule schedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(salesCloseAt.plusSeconds(3600))
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(salesOpenAt.minusSeconds(600))
                .build();
        ReflectionTestUtils.setField(schedule, "id", id);
        return schedule;
    }

    private SeatGrade createSeatGrade(Long id, Long scheduleId, String name, int price) {
        SeatGrade grade = SeatGrade.builder()
                .scheduleId(scheduleId)
                .name(name)
                .price(price)
                .build();
        ReflectionTestUtils.setField(grade, "id", id);
        return grade;
    }

    private Seat createSeat(
            Long id,
            Long scheduleId,
            Long seatGradeId,
            String section,
            String rowLabel,
            String seatNumber,
            SeatStatus status) {
        Seat seat = Seat.builder()
                .scheduleId(scheduleId)
                .seatGradeId(seatGradeId)
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .build();
        ReflectionTestUtils.setField(seat, "id", id);
        ReflectionTestUtils.setField(seat, "status", status);
        return seat;
    }
}
