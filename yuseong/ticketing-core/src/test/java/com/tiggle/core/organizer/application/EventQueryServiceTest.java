package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.EventSearchCondition;
import com.tiggle.core.organizer.domain.EventSearchRepository;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class EventQueryServiceTest {

    private static final Long ORGANIZER_ID = 10L;
    private static final Instant BASE_NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventSearchRepository eventSearchRepository;

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    @Mock
    private SeatGradeRepository seatGradeRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private EventImageRepository eventImageRepository;

    @Mock
    private EventImageUrlResolver eventImageUrlResolver;

    private EventQueryService eventQueryService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(BASE_NOW, ZoneOffset.UTC);
        eventQueryService = new EventQueryService(
                eventRepository,
                eventSearchRepository,
                eventScheduleRepository,
                seatGradeRepository,
                seatRepository,
                eventImageRepository,
                eventImageUrlResolver,
                fixedClock);
    }

    @Test
    @DisplayName("공개 행사 목록 검색 시 행사별 첫 번째 이미지 URL과 가장 빠른 공연 일시를 일괄 보강한다")
    void searchesEventsWithFirstThumbnailUrlAndEarliestPerformanceAt() {
        Event first = createEvent(1L, "첫 콘서트");
        Event second = createEvent(2L, "이미지 없는 콘서트");
        EventSearchCondition condition = new EventSearchCondition(EventCategory.CONCERT, null, null, null);
        PageRequest expectedPageable =
                PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<Event> page = new PageImpl<>(List.of(first, second), expectedPageable, 2L);

        String thumbKey = "events/1/550e8400-e29b-41d4-a716-446655440001.jpg";
        String secondKey = "events/1/550e8400-e29b-41d4-a716-446655440002.jpg";
        EventImage thumb = EventImage.builder()
                .eventId(1L)
                .objectKey(thumbKey)
                .contentType("image/jpeg")
                .fileSize(1024L)
                .currentImageCount(0L)
                .build();
        EventImage secondImage = EventImage.builder()
                .eventId(1L)
                .objectKey(secondKey)
                .contentType("image/jpeg")
                .fileSize(1024L)
                .currentImageCount(1L)
                .build();
        Instant earliestPerformance = BASE_NOW.plusSeconds(86400 * 5);

        given(eventSearchRepository.search(condition, expectedPageable)).willReturn(page);
        given(eventImageRepository.findByEventIdInOrderByIdAsc(List.of(1L, 2L)))
                .willReturn(List.of(thumb, secondImage));
        given(eventImageUrlResolver.resolve(thumbKey)).willReturn("https://cdn.tiggle.test/" + thumbKey);
        given(eventScheduleRepository.findEarliestPerformanceAtByEventIds(List.of(1L, 2L)))
                .willReturn(List.of(new StubEarliestPerformance(1L, earliestPerformance)));

        PageResponse<EventSummary> response = eventQueryService.searchEvents(condition, 0, 20, null);

        assertThat(response.totalElements()).isEqualTo(2L);
        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).thumbnailUrl()).isEqualTo("https://cdn.tiggle.test/" + thumbKey);
        assertThat(response.items().get(0).earliestPerformanceAt()).isEqualTo(earliestPerformance);
        assertThat(response.items().get(1).thumbnailUrl()).isNull();
        assertThat(response.items().get(1).earliestPerformanceAt()).isNull();
        verify(eventImageUrlResolver).resolve(thumbKey);
    }

    @Test
    @DisplayName("공개 행사 목록 검색 결과가 비어 있으면 이미지와 회차 일괄 조회를 생략한다")
    void skipsEnrichmentQueriesWhenSearchResultIsEmpty() {
        EventSearchCondition condition = new EventSearchCondition(null, null, null, null);
        PageRequest expectedPageable =
                PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        given(eventSearchRepository.search(condition, expectedPageable)).willReturn(Page.empty(expectedPageable));

        PageResponse<EventSummary> response = eventQueryService.searchEvents(condition, 0, 20, null);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalElements()).isZero();
        verifyNoInteractions(eventImageRepository, eventScheduleRepository, eventImageUrlResolver);
    }

    @Test
    @DisplayName("공개 행사 상세 조회 시 이미지 URL, 회차, 등급별 좌석 수와 총 좌석 수를 조립한다")
    void getsEventDetailWithImagesSchedulesAndSeatGradeCounts() {
        Event event = createEvent(1L, "티글 페스티벌");
        String posterKey = "events/1/550e8400-e29b-41d4-a716-446655440003.jpg";
        EventImage image = EventImage.builder()
                .eventId(1L)
                .objectKey(posterKey)
                .contentType("image/jpeg")
                .fileSize(1024L)
                .currentImageCount(0L)
                .build();
        ReflectionTestUtils.setField(image, "id", 11L);

        EventSchedule schedule = createSchedule(100L, 1L, BASE_NOW.plusSeconds(86400 * 10));
        SeatGrade vip =
                SeatGrade.builder().scheduleId(100L).name("VIP").price(150000).build();
        ReflectionTestUtils.setField(vip, "id", 201L);
        SeatGrade rGrade =
                SeatGrade.builder().scheduleId(100L).name("R").price(110000).build();
        ReflectionTestUtils.setField(rGrade, "id", 202L);

        given(eventRepository.findById(1L)).willReturn(Optional.of(event));
        given(eventImageRepository.findByEventIdOrderByIdAsc(1L)).willReturn(List.of(image));
        given(eventImageUrlResolver.resolve(posterKey)).willReturn("https://cdn.tiggle.test/" + posterKey);
        given(eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(1L)).willReturn(List.of(schedule));
        given(seatGradeRepository.findByScheduleIdInOrderByIdAsc(List.of(100L))).willReturn(List.of(vip, rGrade));
        given(seatRepository.countByScheduleIdsAndSeatGrade(List.of(100L)))
                .willReturn(List.of(new StubSeatGradeSeatCount(100L, 201L, 30L)));

        EventDetail detail = eventQueryService.getEventDetail(1L);

        assertThat(detail.id()).isEqualTo(1L);
        assertThat(detail.title()).isEqualTo("티글 페스티벌");
        assertThat(detail.images())
                .containsExactly(new EventDetail.EventImageDetail(11L, "https://cdn.tiggle.test/" + posterKey));
        assertThat(detail.schedules()).hasSize(1);

        EventDetail.ScheduleDetail scheduleDetail = detail.schedules().get(0);
        assertThat(scheduleDetail.status()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(scheduleDetail.totalSeatCount()).isEqualTo(30L);
        assertThat(scheduleDetail.grades())
                .containsExactly(
                        new EventDetail.SeatGradeDetail(201L, "VIP", 150000, 30L),
                        new EventDetail.SeatGradeDetail(202L, "R", 110000, 0L));
    }

    @Test
    @DisplayName("공개 행사 상세 조회 시 DB 상태가 SCHEDULED라도 서버 시각 기준으로 OPEN과 CLOSED 유효 상태를 반환한다")
    void getsEventDetailWithEffectiveScheduleStatusesByServerClock() {
        Event event = createEvent(1L, "티글 페스티벌");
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

        given(eventRepository.findById(1L)).willReturn(Optional.of(event));
        given(eventImageRepository.findByEventIdOrderByIdAsc(1L)).willReturn(List.of());
        given(eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(1L))
                .willReturn(List.of(dueCloseSchedule, dueOpenSchedule));
        given(seatGradeRepository.findByScheduleIdInOrderByIdAsc(List.of(102L, 101L)))
                .willReturn(List.of());
        given(seatRepository.countByScheduleIdsAndSeatGrade(List.of(102L, 101L)))
                .willReturn(List.of());

        EventDetail detail = eventQueryService.getEventDetail(1L);

        assertThat(detail.schedules()).hasSize(2);
        assertThat(detail.schedules().get(0).status()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(detail.schedules().get(1).status()).isEqualTo(ScheduleStatus.OPEN);
    }

    @Test
    @DisplayName("공개 행사 상세 조회 시 회차가 없으면 등급과 좌석 집계 쿼리를 호출하지 않는다")
    void skipsSeatGradeAndSeatCountLookupsWhenDetailHasNoSchedules() {
        Event event = createEvent(1L, "회차 없는 행사");
        given(eventRepository.findById(1L)).willReturn(Optional.of(event));
        given(eventImageRepository.findByEventIdOrderByIdAsc(1L)).willReturn(List.of());
        given(eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(1L)).willReturn(List.of());

        EventDetail detail = eventQueryService.getEventDetail(1L);

        assertThat(detail.images()).isEmpty();
        assertThat(detail.schedules()).isEmpty();
        verifyNoInteractions(seatGradeRepository, seatRepository);
        verify(eventImageRepository).findByEventIdOrderByIdAsc(1L);
    }

    @Test
    @DisplayName("존재하지 않는 행사 상세 조회 시 EVENT_NOT_FOUND 예외를 던진다")
    void throwsEventNotFoundWhenEventDoesNotExist() {
        given(eventRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventQueryService.getEventDetail(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_FOUND);

        verifyNoInteractions(eventImageRepository, eventScheduleRepository, seatGradeRepository, seatRepository);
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

    private record StubSeatGradeSeatCount(Long getScheduleId, Long getSeatGradeId, long getSeatCount)
            implements SeatRepository.SeatGradeSeatCount {}

    private record StubEarliestPerformance(Long getEventId, Instant getEarliestPerformanceAt)
            implements EventScheduleRepository.EventEarliestPerformance {}
}
