package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ScheduleSeatQueryServiceTest {

    private static final Instant BASE_NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    @Mock
    private SeatGradeRepository seatGradeRepository;

    @Mock
    private SeatRepository seatRepository;

    private ScheduleSeatQueryService scheduleSeatQueryService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(BASE_NOW, ZoneOffset.UTC);
        scheduleSeatQueryService =
                new ScheduleSeatQueryService(eventScheduleRepository, seatGradeRepository, seatRepository, fixedClock);
    }

    @Test
    @DisplayName("회차 좌석 조회 시 서버 시각 기준 유효 상태와 등급별 총 좌석 수 및 잔여 좌석 수, 좌석 목록을 조립한다")
    void getsScheduleSeatsWithEffectiveStatusAndGradeAvailabilityCounts() {
        EventSchedule dueOpenSchedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(BASE_NOW.plusSeconds(7200))
                .salesOpenAt(BASE_NOW)
                .salesCloseAt(BASE_NOW.plusSeconds(3600))
                .now(BASE_NOW.minusSeconds(60))
                .build();
        ReflectionTestUtils.setField(dueOpenSchedule, "id", 10L);

        SeatGrade vip = createSeatGrade(100L, 10L, "VIP", 150000);
        SeatGrade rGrade = createSeatGrade(101L, 10L, "R", 110000);
        SeatGrade unusedGrade = createSeatGrade(102L, 10L, "S", 80000);

        Seat availableVip = createSeat(1001L, 10L, 100L, "A", "1", "1", SeatStatus.AVAILABLE);
        Seat heldVip = createSeat(1002L, 10L, 100L, "A", "1", "2", SeatStatus.HELD);
        Seat soldVip = createSeat(1003L, 10L, 100L, "A", "2", "1", SeatStatus.SOLD);
        Seat availableR = createSeat(1004L, 10L, 101L, "B", "1", "1", SeatStatus.AVAILABLE);

        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(dueOpenSchedule));
        given(seatGradeRepository.findByScheduleIdOrderByIdAsc(10L)).willReturn(List.of(vip, rGrade, unusedGrade));
        given(seatRepository.findByScheduleIdOrderBySectionAscRowLabelAscSeatNumberAsc(10L))
                .willReturn(List.of(availableVip, heldVip, soldVip, availableR));

        ScheduleSeats result = scheduleSeatQueryService.getScheduleSeats(10L);

        assertThat(result.scheduleId()).isEqualTo(10L);
        assertThat(result.eventId()).isEqualTo(1L);
        assertThat(result.performanceAt()).isEqualTo(dueOpenSchedule.getPerformanceAt());
        assertThat(result.salesOpenAt()).isEqualTo(dueOpenSchedule.getSalesOpenAt());
        assertThat(result.salesCloseAt()).isEqualTo(dueOpenSchedule.getSalesCloseAt());
        assertThat(result.status()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(result.grades())
                .containsExactly(
                        new ScheduleSeats.SeatGradeSummary(100L, "VIP", 150000, 3L, 1L),
                        new ScheduleSeats.SeatGradeSummary(101L, "R", 110000, 1L, 1L),
                        new ScheduleSeats.SeatGradeSummary(102L, "S", 80000, 0L, 0L));
        assertThat(result.seats())
                .containsExactly(
                        new ScheduleSeats.SeatSummary(1001L, 100L, "A", "1", "1", SeatStatus.AVAILABLE),
                        new ScheduleSeats.SeatSummary(1002L, 100L, "A", "1", "2", SeatStatus.HELD),
                        new ScheduleSeats.SeatSummary(1003L, 100L, "A", "2", "1", SeatStatus.SOLD),
                        new ScheduleSeats.SeatSummary(1004L, 101L, "B", "1", "1", SeatStatus.AVAILABLE));
        verify(seatRepository).findByScheduleIdOrderBySectionAscRowLabelAscSeatNumberAsc(10L);
    }

    @Test
    @DisplayName("좌석 등급이 등록되지 않은 회차를 조회하면 좌석 조회를 생략하고 빈 목록을 반환한다")
    void skipsSeatLookupAndReturnsEmptyListsWhenNoGradesRegistered() {
        EventSchedule futureSchedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(BASE_NOW.plusSeconds(86400))
                .salesOpenAt(BASE_NOW.plusSeconds(3600))
                .salesCloseAt(BASE_NOW.plusSeconds(7200))
                .now(BASE_NOW)
                .build();
        ReflectionTestUtils.setField(futureSchedule, "id", 20L);

        given(eventScheduleRepository.findById(20L)).willReturn(Optional.of(futureSchedule));
        given(seatGradeRepository.findByScheduleIdOrderByIdAsc(20L)).willReturn(List.of());

        ScheduleSeats result = scheduleSeatQueryService.getScheduleSeats(20L);

        assertThat(result.scheduleId()).isEqualTo(20L);
        assertThat(result.status()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(result.grades()).isEmpty();
        assertThat(result.seats()).isEmpty();
        verifyNoInteractions(seatRepository);
    }

    @Test
    @DisplayName("마감 시각이 도래한 회차는 DB 상태가 SCHEDULED라도 CLOSED 유효 상태로 조회된다")
    void returnsClosedEffectiveStatusWhenSalesCloseAtHasPassed() {
        EventSchedule dueClosedSchedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(BASE_NOW.plusSeconds(3600))
                .salesOpenAt(BASE_NOW.minusSeconds(3600))
                .salesCloseAt(BASE_NOW)
                .now(BASE_NOW.minusSeconds(7200))
                .build();
        ReflectionTestUtils.setField(dueClosedSchedule, "id", 30L);

        given(eventScheduleRepository.findById(30L)).willReturn(Optional.of(dueClosedSchedule));
        given(seatGradeRepository.findByScheduleIdOrderByIdAsc(30L)).willReturn(List.of());

        ScheduleSeats result = scheduleSeatQueryService.getScheduleSeats(30L);

        assertThat(result.status()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("존재하지 않는 회차의 좌석을 조회하면 SCHEDULE_NOT_FOUND 예외를 던진다")
    void throwsScheduleNotFoundWhenScheduleDoesNotExist() {
        given(eventScheduleRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> scheduleSeatQueryService.getScheduleSeats(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_FOUND);

        verifyNoInteractions(seatGradeRepository, seatRepository);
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
