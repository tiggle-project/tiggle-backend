package com.tiggle.core.organizer.application;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회차의 좌석 배치와 등급별 가격 및 잔여석 요약을 조회하는 읽기 전용 서비스입니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ScheduleSeatQueryService {

    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;

    /** 회차의 좌석 선택 화면을 구성하기 위해 서버 시각 기준 유효 상태와 등급별 잔여석 요약 및 좌표 순 좌석 목록을 조회합니다. */
    public ScheduleSeats getScheduleSeats(Long scheduleId) {
        EventSchedule schedule = eventScheduleRepository
                .findById(scheduleId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.SCHEDULE_NOT_FOUND));
        ScheduleStatus effectiveStatus = schedule.effectiveStatus(clock.instant());

        List<SeatGrade> seatGrades = seatGradeRepository.findByScheduleIdOrderByIdAsc(scheduleId);
        if (seatGrades.isEmpty()) {
            return toScheduleSeats(schedule, effectiveStatus, List.of(), List.of());
        }

        List<Seat> seats = seatRepository.findByScheduleIdOrderBySectionAscRowLabelAscSeatNumberAsc(scheduleId);
        // 추가 집계 쿼리를 발생시키지 않기 위해 이미 조회한 좌석 목록을 한 번 순회해 등급별 총 좌석 수와 잔여 좌석 수를 계산합니다.
        Map<Long, Long> totalSeatCountByGradeId = new HashMap<>();
        Map<Long, Long> availableSeatCountByGradeId = new HashMap<>();
        for (Seat seat : seats) {
            totalSeatCountByGradeId.merge(seat.getSeatGradeId(), 1L, Long::sum);
            if (seat.getStatus() == SeatStatus.AVAILABLE) {
                availableSeatCountByGradeId.merge(seat.getSeatGradeId(), 1L, Long::sum);
            }
        }

        List<ScheduleSeats.SeatGradeSummary> gradeSummaries = seatGrades.stream()
                .map(grade -> ScheduleSeats.SeatGradeSummary.builder()
                        .id(grade.getId())
                        .name(grade.getName())
                        .price(grade.getPrice())
                        .totalSeatCount(totalSeatCountByGradeId.getOrDefault(grade.getId(), 0L))
                        .availableSeatCount(availableSeatCountByGradeId.getOrDefault(grade.getId(), 0L))
                        .build())
                .toList();
        List<ScheduleSeats.SeatSummary> seatSummaries = seats.stream()
                .map(seat -> ScheduleSeats.SeatSummary.builder()
                        .id(seat.getId())
                        .seatGradeId(seat.getSeatGradeId())
                        .section(seat.getSection())
                        .rowLabel(seat.getRowLabel())
                        .seatNumber(seat.getSeatNumber())
                        .status(seat.getStatus())
                        .build())
                .toList();

        return toScheduleSeats(schedule, effectiveStatus, gradeSummaries, seatSummaries);
    }

    private ScheduleSeats toScheduleSeats(
            EventSchedule schedule,
            ScheduleStatus effectiveStatus,
            List<ScheduleSeats.SeatGradeSummary> gradeSummaries,
            List<ScheduleSeats.SeatSummary> seatSummaries) {
        return ScheduleSeats.builder()
                .scheduleId(schedule.getId())
                .eventId(schedule.getEventId())
                .performanceAt(schedule.getPerformanceAt())
                .salesOpenAt(schedule.getSalesOpenAt())
                .salesCloseAt(schedule.getSalesCloseAt())
                .status(effectiveStatus)
                .grades(gradeSummaries)
                .seats(seatSummaries)
                .build();
    }
}
