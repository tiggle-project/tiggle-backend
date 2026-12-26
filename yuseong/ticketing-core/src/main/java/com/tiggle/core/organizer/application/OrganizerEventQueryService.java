package com.tiggle.core.organizer.application;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.util.Pageables;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.Builder;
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

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;

    /** 주최자 백오피스 목록 화면을 구성하기 위해 본인이 등록한 행사 목록과 회차별 좌석 및 판매 현황을 페이지네이션해 조회합니다. */
    public PageResponse<OrganizerEventSummary> getMyEvents(Long organizerId, int page, int size, String sort) {
        Sort parsedSort = EventSortParser.parse(sort);
        Pageable pageable = Pageables.normalize(page, size, parsedSort);

        Page<Event> eventPage = eventRepository.findByOrganizerId(organizerId, pageable);
        if (eventPage.isEmpty()) {
            return PageResponse.from(eventPage.map(event -> toOrganizerEventSummary(event, List.of(), Map.of(), null)));
        }

        List<Long> eventIds = eventPage.getContent().stream().map(Event::getId).toList();
        List<EventSchedule> schedules = eventScheduleRepository.findByEventIdInOrderByPerformanceAtAsc(eventIds);
        Map<Long, List<EventSchedule>> schedulesByEventId =
                schedules.stream().collect(Collectors.groupingBy(EventSchedule::getEventId));
        Map<Long, ScheduleSeatCounts> seatCountsByScheduleId = loadSeatCountsByScheduleId(schedules);
        Instant now = clock.instant();

        Page<OrganizerEventSummary> summaryPage = eventPage.map(event -> toOrganizerEventSummary(
                event, schedulesByEventId.getOrDefault(event.getId(), List.of()), seatCountsByScheduleId, now));
        return PageResponse.from(summaryPage);
    }

    private Map<Long, ScheduleSeatCounts> loadSeatCountsByScheduleId(List<EventSchedule> schedules) {
        if (schedules.isEmpty()) {
            return Map.of();
        }
        List<Long> scheduleIds = schedules.stream().map(EventSchedule::getId).toList();
        Map<Long, ScheduleSeatCounts> countsByScheduleId = new HashMap<>();
        for (SeatRepository.ScheduleSeatStatusCount row : seatRepository.countByScheduleIdsGroupByStatus(scheduleIds)) {
            countsByScheduleId.merge(
                    row.getScheduleId(),
                    ScheduleSeatCounts.of(row.getStatus(), row.getSeatCount()),
                    ScheduleSeatCounts::plus);
        }
        return countsByScheduleId;
    }

    private OrganizerEventSummary toOrganizerEventSummary(
            Event event,
            List<EventSchedule> schedules,
            Map<Long, ScheduleSeatCounts> seatCountsByScheduleId,
            Instant now) {
        List<OrganizerEventSummary.ScheduleSalesSummary> scheduleSummaries = schedules.stream()
                .map(schedule -> {
                    ScheduleSeatCounts counts =
                            seatCountsByScheduleId.getOrDefault(schedule.getId(), ScheduleSeatCounts.ZERO);
                    return OrganizerEventSummary.ScheduleSalesSummary.builder()
                            .id(schedule.getId())
                            .performanceAt(schedule.getPerformanceAt())
                            .salesOpenAt(schedule.getSalesOpenAt())
                            .salesCloseAt(schedule.getSalesCloseAt())
                            .status(schedule.effectiveStatus(now))
                            .totalSeatCount(counts.total())
                            .heldSeatCount(counts.held())
                            .soldSeatCount(counts.sold())
                            .build();
                })
                .toList();
        return OrganizerEventSummary.builder()
                .id(event.getId())
                .title(event.getTitle())
                .venue(event.getVenue())
                .category(event.getCategory())
                .createdAt(event.getCreatedAt())
                .updatedAt(event.getUpdatedAt())
                .schedules(scheduleSummaries)
                .build();
    }

    @Builder
    private record ScheduleSeatCounts(long total, long held, long sold) {

        private static final ScheduleSeatCounts ZERO =
                ScheduleSeatCounts.builder().total(0L).held(0L).sold(0L).build();

        private static ScheduleSeatCounts of(SeatStatus status, long count) {
            long held = status == SeatStatus.HELD ? count : 0L;
            long sold = status == SeatStatus.SOLD ? count : 0L;
            return ScheduleSeatCounts.builder()
                    .total(count)
                    .held(held)
                    .sold(sold)
                    .build();
        }

        private ScheduleSeatCounts plus(ScheduleSeatCounts other) {
            return ScheduleSeatCounts.builder()
                    .total(this.total + other.total)
                    .held(this.held + other.held)
                    .sold(this.sold + other.sold)
                    .build();
        }
    }
}
