package com.tiggle.core.reservation.application;

import com.tiggle.core.auth.api.ActiveMemberLockPort;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeat;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매자의 좌석 선점, 예약 생성 및 결제 전 예약 취소 명령을 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationCommandService {

    private final ActiveMemberLockPort activeMemberLockPort;
    private final ScheduleSeatReservationPort scheduleSeatReservationPort;
    private final ReservationRepository reservationRepository;
    private final ReservationPolicy reservationPolicy;
    private final Clock clock;

    @Transactional
    public ReservationDetail createReservation(CreateReservationCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        validateCommand(command);

        // 회원 탈퇴와의 동시 경합을 막기 위해 좌석 행을 선점하기 전에 회원 행 잠금과 활성 상태 검증을 먼저 수행합니다.
        activeMemberLockPort.lockActiveMember(command.memberId());

        Instant now = clock.instant();
        Instant expiresAt = now.plus(reservationPolicy.holdDuration());
        List<HeldSeatSnapshot> heldSeats =
                scheduleSeatReservationPort.holdSeats(command.scheduleId(), command.seatIds(), now);

        List<ReservationSeatSnapshot> seatSnapshots = heldSeats.stream()
                .map(ReservationCommandService::toReservationSeatSnapshot)
                .toList();

        Reservation reservation = Reservation.builder()
                .memberId(command.memberId())
                .scheduleId(command.scheduleId())
                .seatSnapshots(seatSnapshots)
                .now(now)
                .expiresAt(expiresAt)
                .maxSeats(reservationPolicy.maxSeatsPerReservation())
                .build();

        Reservation saved = reservationRepository.save(reservation);
        log.info(
                "좌석 선점 및 예약을 생성했습니다. reservationId={}, memberId={}, scheduleId={}, seatCount={}, totalAmount={}",
                saved.getId(),
                saved.getMemberId(),
                saved.getScheduleId(),
                saved.getSeats().size(),
                saved.getTotalAmount());
        return ReservationDetail.from(saved);
    }

    @Transactional
    public ReservationDetail cancelReservation(CancelReservationCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        validateCancelCommand(command);

        Reservation reservation = reservationRepository
                .findWithSeatsById(command.reservationId())
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
        // 타인에게 예약 상태 정보가 노출되지 않도록 상태 전이보다 소유자 일치 여부를 먼저 검사합니다.
        reservation.validateOwner(command.memberId());

        Instant now = clock.instant();
        reservation.cancel(now);

        List<Long> seatIds =
                reservation.getSeats().stream().map(ReservationSeat::getSeatId).toList();
        scheduleSeatReservationPort.releaseSeats(reservation.getScheduleId(), seatIds);

        log.info(
                "결제 전 예약을 취소하고 선점 좌석을 해제했습니다. reservationId={}, memberId={}, scheduleId={}, seatCount={}",
                reservation.getId(),
                reservation.getMemberId(),
                reservation.getScheduleId(),
                seatIds.size());
        return ReservationDetail.from(reservation);
    }

    private void validateCancelCommand(CancelReservationCommand command) {
        if (command.memberId() == null) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "회원 식별자는 필수입니다.");
        }
        if (command.reservationId() == null) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "예약 식별자는 필수입니다.");
        }
    }

    private void validateCommand(CreateReservationCommand command) {
        if (command.memberId() == null) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "회원 식별자는 필수입니다.");
        }
        if (command.scheduleId() == null) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "회차 식별자는 필수입니다.");
        }

        List<Long> seatIds = command.seatIds();
        int maxSeats = reservationPolicy.maxSeatsPerReservation();
        if (seatIds.isEmpty()) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "좌석은 최소 1석 이상 선택해야 합니다.");
        }
        if (seatIds.size() > maxSeats) {
            throw new BusinessException(
                    ReservationErrorCode.INVALID_INPUT, "좌석은 1회 최대 " + maxSeats + "석까지 선택할 수 있습니다.");
        }

        // 불필요한 organizer 포트 호출과 DB 조회를 막기 위해 좌석 ID의 null과 중복 여부를 선점 전에 검사합니다.
        Set<Long> seen = new HashSet<>(seatIds.size());
        for (Long seatId : seatIds) {
            if (seatId == null) {
                throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "좌석 식별자는 비어 있을 수 없습니다.");
            }
            if (!seen.add(seatId)) {
                throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "중복된 좌석은 함께 예약할 수 없습니다.");
            }
        }
    }

    private static ReservationSeatSnapshot toReservationSeatSnapshot(HeldSeatSnapshot snapshot) {
        return ReservationSeatSnapshot.builder()
                .seatId(snapshot.seatId())
                .section(snapshot.section())
                .rowLabel(snapshot.rowLabel())
                .seatNumber(snapshot.seatNumber())
                .seatGradeName(snapshot.seatGradeName())
                .price(snapshot.price())
                .build();
    }
}
