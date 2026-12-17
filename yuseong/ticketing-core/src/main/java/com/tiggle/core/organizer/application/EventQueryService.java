package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공개 행사 상세 및 목록 조회를 전담하는 읽기 전용 서비스입니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueryService {

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final EventImageRepository eventImageRepository;
    private final EventImageUrlResolver eventImageUrlResolver;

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

        List<EventDetail.ScheduleDetail> scheduleDetails = schedules.stream()
                .map(schedule -> toScheduleDetail(
                        schedule,
                        gradesByScheduleId.getOrDefault(schedule.getId(), List.of()),
                        seatCountByGradeId,
                        totalSeatCountByScheduleId.getOrDefault(schedule.getId(), 0L)))
                .toList();

        return toEventDetail(event, imageDetails, scheduleDetails);
    }

    private EventDetail.ScheduleDetail toScheduleDetail(
            EventSchedule schedule, List<SeatGrade> grades, Map<Long, Long> seatCountByGradeId, long totalSeatCount) {
        List<EventDetail.SeatGradeDetail> gradeDetails = grades.stream()
                .map(grade -> new EventDetail.SeatGradeDetail(
                        grade.getId(),
                        grade.getName(),
                        grade.getPrice(),
                        seatCountByGradeId.getOrDefault(grade.getId(), 0L)))
                .toList();
        return new EventDetail.ScheduleDetail(
                schedule.getId(),
                schedule.getPerformanceAt(),
                schedule.getSalesOpenAt(),
                schedule.getSalesCloseAt(),
                schedule.getStatus(),
                totalSeatCount,
                gradeDetails);
    }

    private EventDetail toEventDetail(
            Event event,
            List<EventDetail.EventImageDetail> imageDetails,
            List<EventDetail.ScheduleDetail> scheduleDetails) {
        return new EventDetail(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getVenue(),
                event.getCategory(),
                event.getCreatedAt(),
                event.getUpdatedAt(),
                imageDetails,
                scheduleDetails);
    }
}
