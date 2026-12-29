package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OrganizerEventQueryServiceTest {

    private static final Long ORGANIZER_ID = 10L;
    private static final Instant BASE_NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    @Mock
    private SeatRepository seatRepository;

    private OrganizerEventQueryService organizerEventQueryService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(BASE_NOW, ZoneOffset.UTC);
        organizerEventQueryService =
                new OrganizerEventQueryService(eventRepository, eventScheduleRepository, seatRepository, fixedClock);
    }

    @Test
    @DisplayName("내 행사 목록 조회 시 회차별 상태 집계로 총 좌석 수와 선점 및 판매 좌석 수를 정확히 조립한다")
    void getsMyEventsWithBatchedSchedulesAndSeatStatusCounts() {
        Event eventWithSchedules = createEvent(1L, "콘서트 A");
        Event eventWithoutSchedules = createEvent(2L, "뮤지컬 B");
        EventSchedule schedule = createSchedule(100L, 1L, BASE_NOW.plusSeconds(86400 * 5));

        given(eventRepository.findByOrganizerId(eq(ORGANIZER_ID), any(Pageable.class)))
                .willReturn(
                        new PageImpl<>(List.of(eventWithSchedules, eventWithoutSchedules), PageRequest.of(0, 20), 2));
        given(eventScheduleRepository.findByEventIdInOrderByPerformanceAtAsc(List.of(1L, 2L)))
                .willReturn(List.of(schedule));
        given(seatRepository.countByScheduleIdsGroupByStatus(List.of(100L)))
                .willReturn(List.of(
                        new StubScheduleSeatStatusCount(100L, SeatStatus.AVAILABLE, 30L),
                        new StubScheduleSeatStatusCount(100L, SeatStatus.HELD, 5L),
                        new StubScheduleSeatStatusCount(100L, SeatStatus.SOLD, 10L)));

        PageResponse<OrganizerEventSummary> result = organizerEventQueryService.getMyEvents(ORGANIZER_ID, 0, 20, null);

        assertThat(result.items()).hasSize(2);
        assertThat(result.totalElements()).isEqualTo(2);
        assertThat(result.hasNext()).isFalse();

        OrganizerEventSummary first = result.items().get(0);
        assertThat(first.id()).isEqualTo(1L);
        assertThat(first.schedules()).hasSize(1);
        assertThat(first.schedules().get(0).totalSeatCount()).isEqualTo(45L);
        assertThat(first.schedules().get(0).heldSeatCount()).isEqualTo(5L);
        assertThat(first.schedules().get(0).soldSeatCount()).isEqualTo(10L);
        assertThat(first.schedules().get(0).status()).isEqualTo(ScheduleStatus.SCHEDULED);

        OrganizerEventSummary second = result.items().get(1);
        assertThat(second.id()).isEqualTo(2L);
        assertThat(second.schedules()).isEmpty();
    }

    @Test
    @DisplayName("내 행사 목록 조회 시 DB 상태가 SCHEDULED라도 서버 시각 기준으로 OPEN과 CLOSED 유효 상태를 반환한다")
    void getsMyEventsWithEffectiveScheduleStatusesByServerClock() {
        Event event = createEvent(1L, "콘서트 A");
        EventSchedule dueOpenSchedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(BASE_NOW.plusSeconds(7200))
                .salesOpenAt(BASE_NOW)
                .salesCloseAt(BASE_NOW.plusSeconds(3600))
                .now(BASE_NOW.minusSeconds(60))
                .build();
        ReflectionTestUtils.setField(dueOpenSchedule, "id", 101L);

        EventSchedule dueCloseSchedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(BASE_NOW.plusSeconds(3600))
                .salesOpenAt(BASE_NOW.minusSeconds(3600))
                .salesCloseAt(BASE_NOW)
                .now(BASE_NOW.minusSeconds(7200))
                .build();
        ReflectionTestUtils.setField(dueCloseSchedule, "id", 102L);

        given(eventRepository.findByOrganizerId(eq(ORGANIZER_ID), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(event), PageRequest.of(0, 20), 1));
        given(eventScheduleRepository.findByEventIdInOrderByPerformanceAtAsc(List.of(1L)))
                .willReturn(List.of(dueCloseSchedule, dueOpenSchedule));
        given(seatRepository.countByScheduleIdsGroupByStatus(List.of(102L, 101L)))
                .willReturn(List.of());

        PageResponse<OrganizerEventSummary> result = organizerEventQueryService.getMyEvents(ORGANIZER_ID, 0, 20, null);

        assertThat(result.items()).hasSize(1);
        List<OrganizerEventSummary.ScheduleSalesSummary> summaries =
                result.items().get(0).schedules();
        assertThat(summaries).hasSize(2);
        assertThat(summaries.get(0).status()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(summaries.get(1).status()).isEqualTo(ScheduleStatus.OPEN);
    }

    @Test
    @DisplayName("내 행사 목록이 비어 있으면 회차와 좌석 리포지토리를 호출하지 않는다")
    void skipsScheduleAndSeatLookupsWhenEventPageIsEmpty() {
        given(eventRepository.findByOrganizerId(eq(ORGANIZER_ID), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        PageResponse<OrganizerEventSummary> result = organizerEventQueryService.getMyEvents(ORGANIZER_ID, 0, 20, null);

        assertThat(result.items()).isEmpty();
        assertThat(result.totalElements()).isZero();
        verifyNoInteractions(eventScheduleRepository, seatRepository);
    }

    @Test
    @DisplayName("조회된 행사들에 회차가 하나도 없으면 좌석 집계 쿼리를 호출하지 않는다")
    void skipsSeatCountLookupWhenSchedulesAreEmpty() {
        Event event = createEvent(1L, "회차 없는 행사");
        given(eventRepository.findByOrganizerId(eq(ORGANIZER_ID), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(event), PageRequest.of(0, 20), 1));
        given(eventScheduleRepository.findByEventIdInOrderByPerformanceAtAsc(List.of(1L)))
                .willReturn(List.of());

        PageResponse<OrganizerEventSummary> result = organizerEventQueryService.getMyEvents(ORGANIZER_ID, 0, 20, null);

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().get(0).schedules()).isEmpty();
        verifyNoInteractions(seatRepository);
    }

    private Event createEvent(Long id, String title) {
        Event event = Event.builder()
                .organizerId(ORGANIZER_ID)
                .title(title)
                .description(title + " 설명")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build();
        ReflectionTestUtils.setField(event, "id", id);
        ReflectionTestUtils.setField(event, "createdAt", BASE_NOW);
        ReflectionTestUtils.setField(event, "updatedAt", BASE_NOW);
        return event;
    }

    private EventSchedule createSchedule(Long id, Long eventId, Instant performanceAt) {
        EventSchedule schedule = EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(performanceAt)
                .salesOpenAt(BASE_NOW.plusSeconds(3600))
                .salesCloseAt(performanceAt.minusSeconds(3600))
                .now(BASE_NOW)
                .build();
        ReflectionTestUtils.setField(schedule, "id", id);
        return schedule;
    }

    private record StubScheduleSeatStatusCount(Long getScheduleId, SeatStatus getStatus, long getSeatCount)
            implements SeatRepository.ScheduleSeatStatusCount {}
}
