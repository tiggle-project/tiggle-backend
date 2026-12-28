package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OrganizerScheduleServiceTest {

    private static final Long ORGANIZER_ID = 10L;
    private static final Long OTHER_ORGANIZER_ID = 20L;
    private static final Long EVENT_ID = 100L;
    private static final Long SCHEDULE_ID = 200L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T00:00:00Z");

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    @Mock
    private SeatGradeRepository seatGradeRepository;

    @Mock
    private SeatRepository seatRepository;

    private OrganizerScheduleService organizerScheduleService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        organizerScheduleService = new OrganizerScheduleService(
                eventRepository, eventScheduleRepository, seatGradeRepository, seatRepository, fixedClock);
    }

    @Test
    @DisplayName("유효한 시각 조건(salesCloseAt == performanceAt 경계 포함)으로 회차를 등록하면 SCHEDULED 회차를 반환한다")
    void createsScheduleSuccessfullyIncludingCloseEqualsPerformanceBoundary() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventScheduleRepository.save(any(EventSchedule.class))).willAnswer(invocation -> {
            EventSchedule schedule = invocation.getArgument(0);
            ReflectionTestUtils.setField(schedule, "id", SCHEDULE_ID);
            return schedule;
        });

        Instant salesOpenAt = FIXED_NOW.plusSeconds(3600);
        Instant performanceAt = FIXED_NOW.plusSeconds(7200);
        CreateScheduleCommand command = createScheduleCommand(ORGANIZER_ID, performanceAt, salesOpenAt, performanceAt);

        ScheduleResult created = organizerScheduleService.createSchedule(command);

        assertThat(created.id()).isEqualTo(SCHEDULE_ID);
        assertThat(created.eventId()).isEqualTo(EVENT_ID);
        assertThat(created.salesOpenAt()).isEqualTo(salesOpenAt);
        assertThat(created.salesCloseAt()).isEqualTo(performanceAt);
        assertThat(created.performanceAt()).isEqualTo(performanceAt);
        assertThat(created.status()).isEqualTo(ScheduleStatus.SCHEDULED);
        verify(eventScheduleRepository).save(any(EventSchedule.class));
    }

    @Test
    @DisplayName("예매 오픈 시각이 현재 시각 이하이면 INVALID_SCHEDULE_TIME 예외로 거절한다")
    void rejectsScheduleWhenSalesOpenAtIsNotAfterNow() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        CreateScheduleCommand command = createScheduleCommand(
                ORGANIZER_ID, FIXED_NOW.plusSeconds(7200), FIXED_NOW, FIXED_NOW.plusSeconds(3600));

        assertThatThrownBy(() -> organizerScheduleService.createSchedule(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("예매 마감 시각이 예매 오픈 시각 이하이면 INVALID_SCHEDULE_TIME 예외로 거절한다")
    void rejectsScheduleWhenSalesCloseAtIsNotAfterSalesOpenAt() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        Instant salesOpenAt = FIXED_NOW.plusSeconds(3600);
        CreateScheduleCommand command =
                createScheduleCommand(ORGANIZER_ID, FIXED_NOW.plusSeconds(7200), salesOpenAt, salesOpenAt);

        assertThatThrownBy(() -> organizerScheduleService.createSchedule(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("예매 마감 시각이 공연 일시보다 이후이면 INVALID_SCHEDULE_TIME 예외로 거절한다")
    void rejectsScheduleWhenSalesCloseAtIsAfterPerformanceAt() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        CreateScheduleCommand command = createScheduleCommand(
                ORGANIZER_ID, FIXED_NOW.plusSeconds(7200), FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7201));

        assertThatThrownBy(() -> organizerScheduleService.createSchedule(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("존재하지 않는 행사에 회차를 등록하면 EVENT_NOT_FOUND 예외를 던진다")
    void rejectsScheduleWhenEventDoesNotExist() {
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.empty());
        CreateScheduleCommand command = createScheduleCommand(
                ORGANIZER_ID, FIXED_NOW.plusSeconds(10800), FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));

        assertThatThrownBy(() -> organizerScheduleService.createSchedule(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_FOUND);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("다른 주최자의 행사에 회차를 등록하면 EVENT_FORBIDDEN 예외를 던진다")
    void rejectsScheduleByOtherOrganizer() {
        Event event = createPersistedEvent();
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        CreateScheduleCommand command = createScheduleCommand(
                OTHER_ORGANIZER_ID,
                FIXED_NOW.plusSeconds(10800),
                FIXED_NOW.plusSeconds(3600),
                FIXED_NOW.plusSeconds(7200));

        assertThatThrownBy(() -> organizerScheduleService.createSchedule(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("SCHEDULED 회차에 좌석 배치를 일괄 교체하면 좌석 삭제 후 등급 삭제 순서로 교체하고 미사용 등급은 0석으로 요약 반환한다")
    void replacesSeatLayoutInForeignKeyOrderWithUnusedGradeAllowed() {
        EventSchedule schedule = createPersistedSchedule();
        Event event = createPersistedEvent();
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(schedule));
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(seatGradeRepository.saveAll(anyList())).willAnswer(invocation -> {
            List<SeatGrade> grades = invocation.getArgument(0);
            long nextId = 1L;
            for (SeatGrade grade : grades) {
                ReflectionTestUtils.setField(grade, "id", nextId++);
            }
            return grades;
        });
        given(seatRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));

        ReplaceSeatLayoutCommand command = replaceSeatLayoutCommand(
                ORGANIZER_ID,
                List.of(
                        new ReplaceSeatLayoutCommand.SeatGradeInput(" VIP ", 150_000),
                        new ReplaceSeatLayoutCommand.SeatGradeInput("R", 110_000),
                        new ReplaceSeatLayoutCommand.SeatGradeInput("S", 80_000)),
                List.of(
                        new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP"),
                        new ReplaceSeatLayoutCommand.SeatInput("A", "1", "2", "VIP"),
                        new ReplaceSeatLayoutCommand.SeatInput("B", "2", "1", "R")));

        SeatLayoutSummary summary = organizerScheduleService.replaceSeatLayout(command);

        assertThat(summary.scheduleId()).isEqualTo(SCHEDULE_ID);
        assertThat(summary.totalSeatCount()).isEqualTo(3);
        assertThat(summary.grades())
                .containsExactly(
                        new SeatLayoutSummary.GradeSummary(1L, "VIP", 150_000, 2),
                        new SeatLayoutSummary.GradeSummary(2L, "R", 110_000, 1),
                        new SeatLayoutSummary.GradeSummary(3L, "S", 80_000, 0));

        InOrder inOrder = inOrder(seatRepository, seatGradeRepository);
        inOrder.verify(seatRepository).deleteByScheduleId(SCHEDULE_ID);
        inOrder.verify(seatGradeRepository).deleteByScheduleId(SCHEDULE_ID);
        inOrder.verify(seatGradeRepository).saveAll(anyList());
        inOrder.verify(seatRepository).saveAll(anyList());
    }

    @Test
    @DisplayName("중복 등급명(공백 제거 기준), 0 이하 가격, 빈 등급 목록은 DB 조회 없이 INVALID_SEAT_GRADE_INPUT 예외로 거절한다")
    void rejectsInvalidGradesWithoutRepositoryLookup() {
        ReplaceSeatLayoutCommand duplicateGrade = replaceSeatLayoutCommand(
                ORGANIZER_ID,
                List.of(
                        new ReplaceSeatLayoutCommand.SeatGradeInput("VIP", 150_000),
                        new ReplaceSeatLayoutCommand.SeatGradeInput(" VIP ", 120_000)),
                List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP")));
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(duplicateGrade))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        ReplaceSeatLayoutCommand zeroPrice = replaceSeatLayoutCommand(
                ORGANIZER_ID,
                List.of(new ReplaceSeatLayoutCommand.SeatGradeInput("VIP", 0)),
                List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP")));
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(zeroPrice))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        ReplaceSeatLayoutCommand emptyGrades = replaceSeatLayoutCommand(
                ORGANIZER_ID, List.of(), List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP")));
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(emptyGrades))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        verifyNoInteractions(eventScheduleRepository, eventRepository, seatGradeRepository, seatRepository);
    }

    @Test
    @DisplayName("중복 좌석 좌표, 정의되지 않은 등급 참조, 빈 좌석 목록은 DB 조회 없이 INVALID_SEAT_INPUT 예외로 거절한다")
    void rejectsInvalidSeatsWithoutRepositoryLookup() {
        List<ReplaceSeatLayoutCommand.SeatGradeInput> validGrades =
                List.of(new ReplaceSeatLayoutCommand.SeatGradeInput("VIP", 150_000));

        ReplaceSeatLayoutCommand duplicateSeat = replaceSeatLayoutCommand(
                ORGANIZER_ID,
                validGrades,
                List.of(
                        new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP"),
                        new ReplaceSeatLayoutCommand.SeatInput(" A ", "1", " 1", "VIP")));
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(duplicateSeat))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        ReplaceSeatLayoutCommand unknownGrade = replaceSeatLayoutCommand(
                ORGANIZER_ID, validGrades, List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "R")));
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(unknownGrade))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        ReplaceSeatLayoutCommand emptySeats = replaceSeatLayoutCommand(ORGANIZER_ID, validGrades, List.of());
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(emptySeats))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        verifyNoInteractions(eventScheduleRepository, eventRepository, seatGradeRepository, seatRepository);
    }

    @Test
    @DisplayName("등급 20개 초과 또는 좌석 20,000석 초과 요청은 DB 조회 없이 각각 400 예외로 거절한다")
    void rejectsSeatLayoutWhenGradeOrSeatLimitExceededWithoutRepositoryLookup() {
        List<ReplaceSeatLayoutCommand.SeatGradeInput> tooManyGrades = IntStream.rangeClosed(1, 21)
                .mapToObj(i -> new ReplaceSeatLayoutCommand.SeatGradeInput("GRADE-" + i, 100_000))
                .toList();
        ReplaceSeatLayoutCommand gradeLimitExceeded = replaceSeatLayoutCommand(
                ORGANIZER_ID, tooManyGrades, List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "GRADE-1")));

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(gradeLimitExceeded))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        List<ReplaceSeatLayoutCommand.SeatGradeInput> singleGrade =
                List.of(new ReplaceSeatLayoutCommand.SeatGradeInput("VIP", 150_000));
        List<ReplaceSeatLayoutCommand.SeatInput> tooManySeats = IntStream.rangeClosed(1, 20_001)
                .mapToObj(i -> new ReplaceSeatLayoutCommand.SeatInput(
                        "A", String.valueOf((i - 1) / 100 + 1), String.valueOf((i - 1) % 100 + 1), "VIP"))
                .toList();
        ReplaceSeatLayoutCommand seatLimitExceeded = replaceSeatLayoutCommand(ORGANIZER_ID, singleGrade, tooManySeats);

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(seatLimitExceeded))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        verifyNoInteractions(eventScheduleRepository, eventRepository, seatGradeRepository, seatRepository);
    }

    @Test
    @DisplayName("경계값인 등급 20개와 좌석 20,000석 요청은 정상적으로 일괄 교체된다")
    void replacesSeatLayoutSuccessfullyAtMaxGradeAndSeatBoundaries() {
        EventSchedule schedule = createPersistedSchedule();
        Event event = createPersistedEvent();
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(schedule));
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));
        given(seatGradeRepository.saveAll(anyList())).willAnswer(invocation -> {
            List<SeatGrade> grades = invocation.getArgument(0);
            long nextId = 1L;
            for (SeatGrade grade : grades) {
                ReflectionTestUtils.setField(grade, "id", nextId++);
            }
            return grades;
        });
        given(seatRepository.saveAll(anyList())).willAnswer(invocation -> invocation.getArgument(0));

        List<ReplaceSeatLayoutCommand.SeatGradeInput> maxGrades = IntStream.rangeClosed(1, 20)
                .mapToObj(i -> new ReplaceSeatLayoutCommand.SeatGradeInput("GRADE-" + i, 50_000 + i * 1_000))
                .toList();
        List<ReplaceSeatLayoutCommand.SeatInput> maxSeats = IntStream.rangeClosed(1, 20_000)
                .mapToObj(i -> new ReplaceSeatLayoutCommand.SeatInput(
                        "A",
                        String.valueOf((i - 1) / 100 + 1),
                        String.valueOf((i - 1) % 100 + 1),
                        "GRADE-" + ((i - 1) % 20 + 1)))
                .toList();
        ReplaceSeatLayoutCommand command = replaceSeatLayoutCommand(ORGANIZER_ID, maxGrades, maxSeats);

        SeatLayoutSummary summary = organizerScheduleService.replaceSeatLayout(command);

        assertThat(summary.scheduleId()).isEqualTo(SCHEDULE_ID);
        assertThat(summary.totalSeatCount()).isEqualTo(20_000);
        assertThat(summary.grades()).hasSize(20);
        assertThat(summary.grades())
                .allSatisfy(gradeSummary -> assertThat(gradeSummary.seatCount()).isEqualTo(1_000));
        verify(seatGradeRepository).saveAll(anyList());
        verify(seatRepository).saveAll(anyList());
    }

    @Test
    @DisplayName("OPEN 또는 CLOSED 상태의 회차에 좌석 일괄 등록을 시도하면 SEAT_LAYOUT_NOT_MODIFIABLE 예외로 거절한다")
    void rejectsSeatLayoutReplacementWhenScheduleIsOpenOrClosed() {
        Event event = createPersistedEvent();
        ReplaceSeatLayoutCommand command = validSeatLayoutCommand(ORGANIZER_ID);

        EventSchedule openSchedule = createPersistedSchedule();
        openSchedule.open();
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(openSchedule));
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        EventSchedule closedSchedule = createPersistedSchedule();
        closedSchedule.close();
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(closedSchedule));

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        verifyNoInteractions(seatGradeRepository, seatRepository);
    }

    @Test
    @DisplayName("DB 상태가 SCHEDULED라도 서버 시각이 salesOpenAt 이상이면 좌석 일괄 교체를 409 예외로 거절한다")
    void rejectsSeatLayoutReplacementWhenSalesOpenAtHasReachedEvenIfStatusIsScheduled() {
        Event event = createPersistedEvent();
        EventSchedule dueSchedule = EventSchedule.builder()
                .eventId(EVENT_ID)
                .performanceAt(FIXED_NOW.plusSeconds(7200))
                .salesOpenAt(FIXED_NOW)
                .salesCloseAt(FIXED_NOW.plusSeconds(3600))
                .now(FIXED_NOW.minusSeconds(60))
                .build();
        ReflectionTestUtils.setField(dueSchedule, "id", SCHEDULE_ID);

        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(dueSchedule));
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(validSeatLayoutCommand(ORGANIZER_ID)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        verifyNoInteractions(seatGradeRepository, seatRepository);
    }

    @Test
    @DisplayName("존재하지 않는 회차나 타 주최자의 회차에 좌석 일괄 등록을 시도하면 각각 404, 403 예외를 던진다")
    void rejectsSeatLayoutReplacementWhenScheduleNotFoundOrForbidden() {
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.empty());
        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(validSeatLayoutCommand(ORGANIZER_ID)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SCHEDULE_NOT_FOUND);

        EventSchedule schedule = createPersistedSchedule();
        Event event = createPersistedEvent();
        given(eventScheduleRepository.findByIdWithOptimisticForceIncrement(SCHEDULE_ID))
                .willReturn(Optional.of(schedule));
        given(eventRepository.findById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> organizerScheduleService.replaceSeatLayout(validSeatLayoutCommand(OTHER_ORGANIZER_ID)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);

        verifyNoInteractions(seatGradeRepository, seatRepository);
    }

    private Event createPersistedEvent() {
        Event event = Event.builder()
                .organizerId(ORGANIZER_ID)
                .title("티글 콘서트")
                .description("단독 공연입니다.")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build();
        ReflectionTestUtils.setField(event, "id", EVENT_ID);
        return event;
    }

    private EventSchedule createPersistedSchedule() {
        EventSchedule schedule = EventSchedule.builder()
                .eventId(EVENT_ID)
                .performanceAt(FIXED_NOW.plusSeconds(10800))
                .salesOpenAt(FIXED_NOW.plusSeconds(3600))
                .salesCloseAt(FIXED_NOW.plusSeconds(7200))
                .now(FIXED_NOW)
                .build();
        ReflectionTestUtils.setField(schedule, "id", SCHEDULE_ID);
        return schedule;
    }

    private CreateScheduleCommand createScheduleCommand(
            Long organizerId, Instant performanceAt, Instant salesOpenAt, Instant salesCloseAt) {
        return CreateScheduleCommand.builder()
                .organizerId(organizerId)
                .eventId(EVENT_ID)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .build();
    }

    private ReplaceSeatLayoutCommand replaceSeatLayoutCommand(
            Long organizerId,
            List<ReplaceSeatLayoutCommand.SeatGradeInput> grades,
            List<ReplaceSeatLayoutCommand.SeatInput> seats) {
        return ReplaceSeatLayoutCommand.builder()
                .organizerId(organizerId)
                .scheduleId(SCHEDULE_ID)
                .grades(grades)
                .seats(seats)
                .build();
    }

    private ReplaceSeatLayoutCommand validSeatLayoutCommand(Long organizerId) {
        return replaceSeatLayoutCommand(
                organizerId,
                List.of(new ReplaceSeatLayoutCommand.SeatGradeInput("VIP", 150_000)),
                List.of(new ReplaceSeatLayoutCommand.SeatInput("A", "1", "1", "VIP")));
    }
}
