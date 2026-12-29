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
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주최자의 회차 등록과 좌석 배치 일괄 등록을 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizerScheduleService {

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;

    @Transactional
    public ScheduleResult createSchedule(CreateScheduleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");
        Long eventId = Objects.requireNonNull(command.eventId(), "eventId must not be null");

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
        return ScheduleResult.from(saved);
    }

    @Transactional
    public SeatLayoutSummary replaceSeatLayout(ReplaceSeatLayoutCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");
        Long scheduleId = Objects.requireNonNull(command.scheduleId(), "scheduleId must not be null");

        Map<String, Integer> normalizedGrades = validateAndNormalizeGrades(command.grades());
        List<NormalizedSeat> normalizedSeats = validateAndNormalizeSeats(command.seats(), normalizedGrades.keySet());

        EventSchedule schedule = eventScheduleRepository
                .findByIdWithOptimisticForceIncrement(scheduleId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.SCHEDULE_NOT_FOUND));
        Event event = eventRepository
                .findById(schedule.getEventId())
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
        event.validateOwner(organizerId);
        schedule.validateSeatLayoutModifiable(clock.instant());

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

    private Map<String, Integer> validateAndNormalizeGrades(List<ReplaceSeatLayoutCommand.SeatGradeInput> grades) {
        if (grades.isEmpty()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT, "좌석 등급 목록은 비어 있을 수 없습니다.");
        }
        if (grades.size() > ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT,
                    "좌석 등급은 최대 " + ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE + "개까지 등록할 수 있습니다.");
        }

        Map<String, Integer> normalized = new LinkedHashMap<>();
        for (ReplaceSeatLayoutCommand.SeatGradeInput grade : grades) {
            String name = SeatGrade.normalizeName(grade.name());
            Integer price = SeatGrade.validatePrice(grade.price());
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
            String section = Seat.normalizeSection(seat.section());
            String rowLabel = Seat.normalizeRowLabel(seat.rowLabel());
            String seatNumber = Seat.normalizeSeatNumber(seat.seatNumber());
            String gradeName = SeatGrade.normalizeName(seat.gradeName());

            if (!definedGradeNames.contains(gradeName)) {
                throw new BusinessException(
                        OrganizerErrorCode.INVALID_SEAT_INPUT, "정의되지 않은 좌석 등급을 참조했습니다: " + gradeName);
            }
            SeatCoordinate coordinate = SeatCoordinate.builder()
                    .section(section)
                    .rowLabel(rowLabel)
                    .seatNumber(seatNumber)
                    .build();
            if (!seenCoordinates.add(coordinate)) {
                throw new BusinessException(
                        OrganizerErrorCode.INVALID_SEAT_INPUT,
                        "중복된 좌석 좌표가 포함되어 있습니다: " + section + "-" + rowLabel + "-" + seatNumber);
            }
            normalized.add(NormalizedSeat.builder()
                    .section(section)
                    .rowLabel(rowLabel)
                    .seatNumber(seatNumber)
                    .gradeName(gradeName)
                    .build());
        }
        return normalized;
    }

    @Builder
    private record SeatCoordinate(String section, String rowLabel, String seatNumber) {}

    @Builder
    private record NormalizedSeat(String section, String rowLabel, String seatNumber, String gradeName) {}
}
