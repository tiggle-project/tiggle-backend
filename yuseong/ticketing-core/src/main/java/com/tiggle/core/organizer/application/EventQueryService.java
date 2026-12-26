package com.tiggle.core.organizer.application;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.util.Pageables;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.EventSearchCondition;
import com.tiggle.core.organizer.domain.EventSearchRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개 행사 상세 및 목록 조회를 전담하는 읽기 전용 서비스입니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueryService {

    private final EventRepository eventRepository;
    private final EventSearchRepository eventSearchRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final EventImageRepository eventImageRepository;
    private final EventImageUrlResolver eventImageUrlResolver;
    private final Clock clock;

    /** 공개 행사 목록 화면을 구성하기 위해 조건에 맞는 행사 페이지와 대표 썸네일 URL, 가장 빠른 공연 일시를 일괄 조회합니다. */
    public PageResponse<EventSummary> searchEvents(EventSearchCondition condition, int page, int size, String sort) {
        Sort parsedSort = EventSortParser.parse(sort);
        Pageable pageable = Pageables.normalize(page, size, parsedSort);

        Page<Event> eventPage = eventSearchRepository.search(condition, pageable);
        if (eventPage.isEmpty()) {
            return PageResponse.from(eventPage.map(event -> toEventSummary(event, null, null)));
        }

        List<Long> eventIds = eventPage.getContent().stream().map(Event::getId).toList();
        Map<Long, String> thumbnailUrlByEventId = loadThumbnailUrlByEventId(eventIds);
        Map<Long, Instant> earliestPerformanceAtByEventId = loadEarliestPerformanceAtByEventId(eventIds);

        Page<EventSummary> summaryPage = eventPage.map(event -> toEventSummary(
                event, thumbnailUrlByEventId.get(event.getId()), earliestPerformanceAtByEventId.get(event.getId())));
        return PageResponse.from(summaryPage);
    }

    /** 공개 행사 상세 화면을 구성하기 위해 행사 정보와 이미지 URL 목록, 공연 일시 오름차순 회차 및 등급별 좌석 요약을 조회합니다. */
    public EventDetail getEventDetail(Long eventId) {
        Event event = eventRepository
                .findById(eventId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));

        List<EventImage> images = eventImageRepository.findByEventIdOrderByIdAsc(eventId);
        List<EventDetail.EventImageDetail> imageDetails = images.stream()
                .map(image -> new EventDetail.EventImageDetail(
                        image.getId(), eventImageUrlResolver.resolve(image.getObjectKey())))
                .toList();

        List<EventSchedule> schedules = eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(eventId);
        if (schedules.isEmpty()) {
            return toEventDetail(event, imageDetails, List.of());
        }

        List<Long> scheduleIds = schedules.stream().map(EventSchedule::getId).toList();
        List<SeatGrade> seatGrades = seatGradeRepository.findByScheduleIdInOrderByIdAsc(scheduleIds);
        Map<Long, List<SeatGrade>> gradesByScheduleId =
                seatGrades.stream().collect(Collectors.groupingBy(SeatGrade::getScheduleId));

        List<SeatRepository.SeatGradeSeatCount> gradeCounts =
                seatRepository.countByScheduleIdsAndSeatGrade(scheduleIds);
        Map<Long, Long> seatCountByGradeId = new HashMap<>();
        Map<Long, Long> totalSeatCountByScheduleId = new HashMap<>();
        for (SeatRepository.SeatGradeSeatCount row : gradeCounts) {
            seatCountByGradeId.put(row.getSeatGradeId(), row.getSeatCount());
            totalSeatCountByScheduleId.merge(row.getScheduleId(), row.getSeatCount(), Long::sum);
        }

        Instant now = clock.instant();
        List<EventDetail.ScheduleDetail> scheduleDetails = schedules.stream()
                .map(schedule -> toScheduleDetail(
                        schedule,
                        gradesByScheduleId.getOrDefault(schedule.getId(), List.of()),
                        seatCountByGradeId,
                        totalSeatCountByScheduleId.getOrDefault(schedule.getId(), 0L),
                        now))
                .toList();

        return toEventDetail(event, imageDetails, scheduleDetails);
    }

    private Map<Long, String> loadThumbnailUrlByEventId(List<Long> eventIds) {
        List<EventImage> images = eventImageRepository.findByEventIdInOrderByIdAsc(eventIds);
        Map<Long, String> thumbnailUrlByEventId = new HashMap<>();
        for (EventImage image : images) {
            thumbnailUrlByEventId.computeIfAbsent(
                    image.getEventId(), ignored -> eventImageUrlResolver.resolve(image.getObjectKey()));
        }
        return thumbnailUrlByEventId;
    }

    private Map<Long, Instant> loadEarliestPerformanceAtByEventId(List<Long> eventIds) {
        return eventScheduleRepository.findEarliestPerformanceAtByEventIds(eventIds).stream()
                .collect(Collectors.toMap(
                        EventScheduleRepository.EventEarliestPerformance::getEventId,
                        EventScheduleRepository.EventEarliestPerformance::getEarliestPerformanceAt));
    }

    private EventSummary toEventSummary(Event event, String thumbnailUrl, Instant earliestPerformanceAt) {
        return EventSummary.builder()
                .id(event.getId())
                .title(event.getTitle())
                .venue(event.getVenue())
                .category(event.getCategory())
                .createdAt(event.getCreatedAt())
                .updatedAt(event.getUpdatedAt())
                .thumbnailUrl(thumbnailUrl)
                .earliestPerformanceAt(earliestPerformanceAt)
                .build();
    }

    private EventDetail.ScheduleDetail toScheduleDetail(
            EventSchedule schedule,
            List<SeatGrade> grades,
            Map<Long, Long> seatCountByGradeId,
            long totalSeatCount,
            Instant now) {
        List<EventDetail.SeatGradeDetail> gradeDetails = grades.stream()
                .map(grade -> new EventDetail.SeatGradeDetail(
                        grade.getId(),
                        grade.getName(),
                        grade.getPrice(),
                        seatCountByGradeId.getOrDefault(grade.getId(), 0L)))
                .toList();
        return EventDetail.ScheduleDetail.builder()
                .id(schedule.getId())
                .performanceAt(schedule.getPerformanceAt())
                .salesOpenAt(schedule.getSalesOpenAt())
                .salesCloseAt(schedule.getSalesCloseAt())
                .status(schedule.effectiveStatus(now))
                .totalSeatCount(totalSeatCount)
                .grades(gradeDetails)
                .build();
    }

    private EventDetail toEventDetail(
            Event event,
            List<EventDetail.EventImageDetail> imageDetails,
            List<EventDetail.ScheduleDetail> scheduleDetails) {
        return EventDetail.builder()
                .id(event.getId())
                .title(event.getTitle())
                .description(event.getDescription())
                .venue(event.getVenue())
                .category(event.getCategory())
                .createdAt(event.getCreatedAt())
                .updatedAt(event.getUpdatedAt())
                .images(imageDetails)
                .schedules(scheduleDetails)
                .build();
    }
}
