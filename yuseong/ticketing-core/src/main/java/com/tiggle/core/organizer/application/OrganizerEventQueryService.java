package com.tiggle.core.organizer.application;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.util.Pageables;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주최자 백오피스 행사 목록 조회를 전담하는 읽기 전용 서비스입니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizerEventQueryService {

    /** M1-3 예약 도메인 구현 전까지 회차별 판매 수는 0으로 반환합니다. */
    private static final long INITIAL_SOLD_SEAT_COUNT = 0L;

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatRepository seatRepository;

    /** 주최자 백오피스 목록 화면을 구성하기 위해 본인이 등록한 행사 목록과 회차별 좌석 및 판매 현황을 페이지네이션해 조회합니다. */
    public PageResponse<OrganizerEventSummary> getMyEvents(Long organizerId, int page, int size, String sort) {
        Sort parsedSort = OrganizerEventSortParser.parse(sort);
        Pageable pageable = Pageables.normalize(page, size, parsedSort);

        Page<Event> eventPage = eventRepository.findByOrganizerId(organizerId, pageable);
        if (eventPage.isEmpty()) {
            return PageResponse.from(eventPage.map(event -> toOrganizerEventSummary(event, List.of(), Map.of())));
        }

        List<Long> eventIds = eventPage.getContent().stream().map(Event::getId).toList();
        List<EventSchedule> schedules = eventScheduleRepository.findByEventIdInOrderByPerformanceAtAsc(eventIds);
        Map<Long, List<EventSchedule>> schedulesByEventId =
                schedules.stream().collect(Collectors.groupingBy(EventSchedule::getEventId));
        Map<Long, Long> seatCountByScheduleId = loadSeatCountByScheduleId(schedules);

        Page<OrganizerEventSummary> summaryPage = eventPage.map(event -> toOrganizerEventSummary(
                event, schedulesByEventId.getOrDefault(event.getId(), List.of()), seatCountByScheduleId));
        return PageResponse.from(summaryPage);
    }

    private Map<Long, Long> loadSeatCountByScheduleId(List<EventSchedule> schedules) {
        if (schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> scheduleIds = schedules.stream().map(EventSchedule::getId).toList();
        return seatRepository.countByScheduleIds(scheduleIds).stream()
                .collect(Collectors.toMap(
                        SeatRepository.ScheduleSeatCount::getScheduleId,
                        SeatRepository.ScheduleSeatCount::getSeatCount));
    }

    private OrganizerEventSummary toOrganizerEventSummary(
            Event event, List<EventSchedule> schedules, Map<Long, Long> seatCountByScheduleId) {
        List<OrganizerEventSummary.ScheduleSalesSummary> scheduleSummaries = schedules.stream()
                .map(schedule -> new OrganizerEventSummary.ScheduleSalesSummary(
                        schedule.getId(),
                        schedule.getPerformanceAt(),
                        schedule.getSalesOpenAt(),
                        schedule.getSalesCloseAt(),
                        schedule.getStatus(),
                        seatCountByScheduleId.getOrDefault(schedule.getId(), 0L),
                        INITIAL_SOLD_SEAT_COUNT))
                .toList();
        return new OrganizerEventSummary(
                event.getId(),
                event.getTitle(),
                event.getVenue(),
                event.getCategory(),
                event.getCreatedAt(),
                event.getUpdatedAt(),
                scheduleSummaries);
    }
}
