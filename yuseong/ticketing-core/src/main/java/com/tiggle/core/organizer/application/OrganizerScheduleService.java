package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주최자의 회차 등록과 좌석 배치 일괄 등록을 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizerScheduleService {

    private static final int MAX_GRADE_NAME_LENGTH = 50;
    private static final int MAX_SECTION_LENGTH = 50;
    private static final int MAX_ROW_LABEL_LENGTH = 20;
    private static final int MAX_SEAT_NUMBER_LENGTH = 20;

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;

    @Transactional
    public EventSchedule createSchedule(Long organizerId, Long eventId, CreateScheduleCommand command) {
        Objects.requireNonNull(organizerId, "organizerId must not be null");
        Objects.requireNonNull(eventId, "eventId must not be null");
        Objects.requireNonNull(command, "command must not be null");

        Event event = eventRepository
                .findById(eventId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
        event.validateOwner(organizerId);

        EventSchedule schedule = EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(command.performanceAt())
                .salesOpenAt(command.salesOpenAt())
                .salesCloseAt(command.salesCloseAt())
                .now(clock.instant())
                .build();
        EventSchedule saved = eventScheduleRepository.save(schedule);

        log.info(
                "행사 회차를 등록했습니다. scheduleId={}, eventId={}, organizerId={}, performanceAt={}",
                saved.getId(),
                saved.getEventId(),
                organizerId,
                saved.getPerformanceAt());
        return saved;
    }

    @Transactional
    public SeatLayoutSummary replaceSeatLayout(Long organizerId, Long scheduleId, ReplaceSeatLayoutCommand command) {
        Objects.requireNonNull(organizerId, "organizerId must not be null");
        Objects.requireNonNull(scheduleId, "scheduleId must not be null");
        Objects.requireNonNull(command, "command must not be null");

        Map<String, Integer> normalizedGrades = validateAndNormalizeGrades(command.grades());
        List<NormalizedSeat> normalizedSeats = validateAndNormalizeSeats(command.seats(), normalizedGrades.keySet());

        EventSchedule schedule = eventScheduleRepository
                .findByIdWithOptimisticForceIncrement(scheduleId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.SCHEDULE_NOT_FOUND));
        Event event = eventRepository
                .findById(schedule.getEventId())
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
        event.validateOwner(organizerId);
        schedule.validateSeatLayoutModifiable();

        seatRepository.deleteByScheduleId(scheduleId);
        seatGradeRepository.deleteByScheduleId(scheduleId);

        List<SeatGrade> gradesToSave = normalizedGrades.entrySet().stream()
                .map(entry -> SeatGrade.builder()
                        .scheduleId(scheduleId)
                        .name(entry.getKey())
                        .price(entry.getValue())
                        .build())
                .toList();
        List<SeatGrade> savedGrades = seatGradeRepository.saveAll(gradesToSave);

        Map<String, SeatGrade> savedGradeByName = new LinkedHashMap<>();
        for (SeatGrade savedGrade : savedGrades) {
            savedGradeByName.put(savedGrade.getName(), savedGrade);
        }

        Map<String, Integer> seatCountByGradeName = new HashMap<>();
        List<Seat> seatsToSave = new ArrayList<>(normalizedSeats.size());
        for (NormalizedSeat seatInput : normalizedSeats) {
            SeatGrade grade = savedGradeByName.get(seatInput.gradeName());
            seatsToSave.add(Seat.builder()
                    .scheduleId(scheduleId)
                    .seatGradeId(grade.getId())
                    .section(seatInput.section())
                    .rowLabel(seatInput.rowLabel())
                    .seatNumber(seatInput.seatNumber())
                    .build());
            seatCountByGradeName.merge(grade.getName(), 1, Integer::sum);
        }
        seatRepository.saveAll(seatsToSave);

        List<SeatLayoutSummary.GradeSummary> gradeSummaries = savedGrades.stream()
                .map(grade -> new SeatLayoutSummary.GradeSummary(
                        grade.getId(),
                        grade.getName(),
                        grade.getPrice(),
                        seatCountByGradeName.getOrDefault(grade.getName(), 0)))
                .toList();

        log.info(
                "회차 좌석 배치를 일괄 교체했습니다. scheduleId={}, eventId={}, organizerId={}, gradeCount={}, seatCount={}",
                scheduleId,
                event.getId(),
                organizerId,
                savedGrades.size(),
                seatsToSave.size());

        return new SeatLayoutSummary(scheduleId, seatsToSave.size(), gradeSummaries);
    }

    private Map<String, Integer> validateAndNormalizeGrades(List<ReplaceSeatLayoutCommand.GradeInput> grades) {
        if (grades.isEmpty()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급 목록은 비어 있을 수 없습니다.");
        }
        if (grades.size() > ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT,
                    "좌석 등급은 최대 " + ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE + "개까지 등록할 수 있습니다.");
        }

        Map<String, Integer> normalized = new LinkedHashMap<>();
        for (ReplaceSeatLayoutCommand.GradeInput grade : grades) {
            if (grade == null) {
                throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급 항목이 비어 있습니다.");
            }
            String name = normalizeRequiredText(
                    grade.name(), MAX_GRADE_NAME_LENGTH, OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급명");
            Integer price = grade.price();
            if (price == null || price <= 0) {
                throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급 가격은 1원 이상이어야 합니다.");
            }
            if (normalized.putIfAbsent(name, price) != null) {
                throw new BusinessException(
                        OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "중복된 좌석 등급명이 포함되어 있습니다: " + name);
            }
        }
        return normalized;
    }

    private List<NormalizedSeat> validateAndNormalizeSeats(
            List<ReplaceSeatLayoutCommand.SeatInput> seats, Set<String> definedGradeNames) {
        if (seats.isEmpty()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 목록은 비어 있을 수 없습니다.");
        }
        if (seats.size() > ReplaceSeatLayoutCommand.MAX_SEATS_PER_SCHEDULE) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_INPUT,
                    "좌석은 최대 " + ReplaceSeatLayoutCommand.MAX_SEATS_PER_SCHEDULE + "석까지 등록할 수 있습니다.");
        }

        Set<SeatCoordinate> seenCoordinates = new HashSet<>(seats.size());
        List<NormalizedSeat> normalized = new ArrayList<>(seats.size());
        for (ReplaceSeatLayoutCommand.SeatInput seat : seats) {
            if (seat == null) {
                throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 항목이 비어 있습니다.");
            }
            String section = normalizeRequiredText(
                    seat.section(), MAX_SECTION_LENGTH, OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 구역");
            String rowLabel = normalizeRequiredText(
                    seat.rowLabel(), MAX_ROW_LABEL_LENGTH, OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 열");
            String seatNumber = normalizeRequiredText(
                    seat.seatNumber(), MAX_SEAT_NUMBER_LENGTH, OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 번호");
            String gradeName = normalizeRequiredText(
                    seat.gradeName(), MAX_GRADE_NAME_LENGTH, OrganizerErrorCode.INVALID_SEAT_INPUT, "좌석 등급명");

            if (!definedGradeNames.contains(gradeName)) {
                throw new BusinessException(
                        OrganizerErrorCode.INVALID_SEAT_INPUT, "정의되지 않은 좌석 등급을 참조했습니다: " + gradeName);
            }
            SeatCoordinate coordinate = new SeatCoordinate(section, rowLabel, seatNumber);
            if (!seenCoordinates.add(coordinate)) {
                throw new BusinessException(
                        OrganizerErrorCode.INVALID_SEAT_INPUT,
                        "중복된 좌석 좌표가 포함되어 있습니다: " + section + "-" + rowLabel + "-" + seatNumber);
            }
            normalized.add(new NormalizedSeat(section, rowLabel, seatNumber, gradeName));
        }
        return normalized;
    }

    private String normalizeRequiredText(String value, int maxLength, OrganizerErrorCode errorCode, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(errorCode, fieldName + "은(는) 비어 있을 수 없습니다.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(errorCode, fieldName + "은(는) " + maxLength + "자를 초과할 수 없습니다.");
        }
        return trimmed;
    }

    private record SeatCoordinate(String section, String rowLabel, String seatNumber) {}

    private record NormalizedSeat(String section, String rowLabel, String seatNumber, String gradeName) {}
}
