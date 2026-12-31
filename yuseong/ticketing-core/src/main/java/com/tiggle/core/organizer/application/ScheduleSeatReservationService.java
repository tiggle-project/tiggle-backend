package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 예약 도메인에 좌석 선점과 해제 기능을 제공하는 공개 창구 구현 서비스입니다. */
@Service
@RequiredArgsConstructor
public class ScheduleSeatReservationService implements ScheduleSeatReservationPort {

    private static final Comparator<Seat> SEAT_COORDINATE_ORDER = Comparator.comparing(Seat::getSection)
            .thenComparing(Seat::getRowLabel)
            .thenComparing(Seat::getSeatNumber);

    private final EventScheduleRepository eventScheduleRepository;
    private final SeatRepository seatRepository;
    private final SeatGradeRepository seatGradeRepository;

    @Override
    @Transactional
    public List<HeldSeatSnapshot> holdSeats(HoldSeatsCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        validateScheduleId(command.scheduleId());
        validateSeatIds(command.seatIds());
        Objects.requireNonNull(command.requestedAt(), "requestedAt must not be null");
        Objects.requireNonNull(command.lockMode(), "lockMode must not be null");

        EventSchedule schedule = eventScheduleRepository
                .findById(command.scheduleId())
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.SCHEDULE_NOT_FOUND));
        if (!schedule.isBookableAt(command.requestedAt())) {
            throw new BusinessException(OrganizerErrorCode.SCHEDULE_NOT_BOOKABLE);
        }

        List<Seat> seats = loadSeatsForHold(command.scheduleId(), command.seatIds(), command.lockMode());
        applyHold(seats, command);

        Set<Long> gradeIds = seats.stream().map(Seat::getSeatGradeId).collect(Collectors.toSet());
        Map<Long, SeatGrade> gradeById = seatGradeRepository.findAllById(gradeIds).stream()
                .collect(Collectors.toMap(SeatGrade::getId, Function.identity()));

        return seats.stream()
                .sorted(SEAT_COORDINATE_ORDER)
                .map(seat -> toHeldSeatSnapshot(seat, gradeById))
                .toList();
    }

    @Override
    @Transactional
    public void releaseSeats(Long scheduleId, List<Long> seatIds) {
        validateScheduleId(scheduleId);
        validateSeatIds(seatIds);

        List<Seat> seats = loadValidatedSeats(scheduleId, seatIds);
        for (Seat seat : seats) {
            seat.release();
        }
    }

    private void validateScheduleId(Long scheduleId) {
        if (scheduleId == null) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_SELECTION, "회차 식별자는 필수입니다.");
        }
    }

    private void validateSeatIds(List<Long> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_SELECTION, "좌석은 최소 1석 이상 선택해야 합니다.");
        }
        Set<Long> seen = new HashSet<>(seatIds.size());
        for (Long seatId : seatIds) {
            if (seatId == null) {
                throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_SELECTION, "좌석 식별자는 비어 있을 수 없습니다.");
            }
            if (!seen.add(seatId)) {
                throw new BusinessException(OrganizerErrorCode.INVALID_SEAT_SELECTION, "중복된 좌석은 함께 요청할 수 없습니다.");
            }
        }
    }

    private void applyHold(List<Seat> seats, HoldSeatsCommand command) {
        if (command.lockMode() == SeatHoldLockMode.NO_LOCK) {
            // @Version 도입 이후에도 제어 없음(NONE) 전략의 더티 체킹 충돌을 피하기 위해 엔티티의 필드를 바꾸지 않고 비버전 JPQL로 갱신합니다.
            for (Seat seat : seats) {
                seat.validateAvailableForHold();
            }
            int updatedCount = seatRepository.markSeatsHeldWithoutVersionCheck(
                    command.scheduleId(), command.seatIds(), command.requestedAt());
            if (updatedCount != command.seatIds().size()) {
                throw new IllegalStateException("비버전 좌석 선점 업데이트의 대상 행 수가 일치하지 않습니다. expected="
                        + command.seatIds().size()
                        + ", actual="
                        + updatedCount);
            }
            return;
        }
        for (Seat seat : seats) {
            seat.hold();
        }
    }

    private List<Seat> loadSeatsForHold(Long scheduleId, List<Long> seatIds, SeatHoldLockMode lockMode) {
        return switch (lockMode) {
            case NO_LOCK, DEFAULT -> loadValidatedSeats(scheduleId, seatIds);
            case PESSIMISTIC_WRITE -> loadValidatedSeatsForUpdate(scheduleId, seatIds);
        };
    }

    private List<Seat> loadValidatedSeats(Long scheduleId, List<Long> seatIds) {
        List<Seat> seats =
                seatRepository.findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(scheduleId, seatIds);
        if (seats.size() != seatIds.size()) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_SELECTION, "해당 회차에 속하지 않거나 존재하지 않는 좌석이 포함되어 있습니다.");
        }
        return seats;
    }

    private List<Seat> loadValidatedSeatsForUpdate(Long scheduleId, List<Long> seatIds) {
        // 다중 좌석 비관적 락의 교착 상태를 막기 위해 불변 식별자 오름차순으로 행 잠금을 획득합니다.
        List<Seat> seats = seatRepository.findByScheduleIdAndIdInOrderByIdAscForUpdate(scheduleId, seatIds);
        if (seats.size() != seatIds.size()) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_SEAT_SELECTION, "해당 회차에 속하지 않거나 존재하지 않는 좌석이 포함되어 있습니다.");
        }
        return seats;
    }

    private HeldSeatSnapshot toHeldSeatSnapshot(Seat seat, Map<Long, SeatGrade> gradeById) {
        SeatGrade grade = gradeById.get(seat.getSeatGradeId());
        if (grade == null) {
            throw new IllegalStateException("좌석 등급을 찾을 수 없습니다. seatGradeId=" + seat.getSeatGradeId());
        }
        return HeldSeatSnapshot.builder()
                .seatId(seat.getId())
                .section(seat.getSection())
                .rowLabel(seat.getRowLabel())
                .seatNumber(seat.getSeatNumber())
                .seatGradeName(grade.getName())
                .price(grade.getPrice())
                .build();
    }
}
