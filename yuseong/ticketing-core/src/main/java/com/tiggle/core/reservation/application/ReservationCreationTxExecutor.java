package com.tiggle.core.reservation.application;

import com.tiggle.core.auth.api.ActiveMemberLockPort;
import com.tiggle.core.organizer.api.HeldSeatSnapshot;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 동시성 전략의 바깥 경계(재시도와 분산 락)와 DB 트랜잭션을 분리하기 위해,
 * 회원 행 잠금과 좌석 선점과 예약 저장을 하나의 트랜잭션으로 실행하는 컴포넌트입니다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationCreationTxExecutor {

    private final ActiveMemberLockPort activeMemberLockPort;
    private final ScheduleSeatReservationPort scheduleSeatReservationPort;
    private final ReservationRepository reservationRepository;
    private final ReservationPolicy reservationPolicy;
    private final Clock clock;
    private final JdbcTemplate jdbcTemplate;

    /** 단일 트랜잭션의 원자성을 보장하기 위해 회원 행을 잠근 뒤 좌석을 선점하고 예약을 저장합니다. */
    @Transactional
    public ReservationDetail execute(CreateReservationCommand command, SeatHoldLockMode lockMode) {
        return executeInternal(command, lockMode, null);
    }

    /** 비관적 락의 대기 시간 상한을 트랜잭션 로컬로 적용한 뒤 회원 잠금, 좌석 선점, 예약 저장을 수행합니다. */
    @Transactional
    public ReservationDetail execute(
            CreateReservationCommand command, SeatHoldLockMode lockMode, Duration lockTimeout) {
        Objects.requireNonNull(lockTimeout, "lockTimeout must not be null");
        if (lockTimeout.toMillis() < 1L) {
            throw new IllegalArgumentException("lockTimeout must be at least 1ms");
        }
        return executeInternal(command, lockMode, lockTimeout);
    }

    private ReservationDetail executeInternal(
            CreateReservationCommand command, SeatHoldLockMode lockMode, Duration lockTimeout) {
        Objects.requireNonNull(command, "command must not be null");
        Objects.requireNonNull(lockMode, "lockMode must not be null");

        // 회원 탈퇴와의 동시 경합을 막기 위해 좌석 행을 선점하기 전에 회원 행 잠금과 활성 상태 검증을 먼저 수행합니다.
        activeMemberLockPort.lockActiveMember(command.memberId());

        if (lockTimeout != null) {
            // PostgreSQL은 Hibernate의 양수 lock.timeout 힌트를 무시하므로 트랜잭션 종료 시 자동 복원되는 로컬 설정으로 대기 상한을 적용합니다.
            jdbcTemplate.queryForObject(
                    "SELECT set_config('lock_timeout', ?, true)", String.class, lockTimeout.toMillis() + "ms");
        }

        Instant now = clock.instant();
        Instant expiresAt = now.plus(reservationPolicy.holdDuration());
        HoldSeatsCommand holdCommand = HoldSeatsCommand.builder()
                .scheduleId(command.scheduleId())
                .seatIds(command.seatIds())
                .requestedAt(now)
                .lockMode(lockMode)
                .build();
        List<HeldSeatSnapshot> heldSeats = scheduleSeatReservationPort.holdSeats(holdCommand);

        List<ReservationSeatSnapshot> seatSnapshots = heldSeats.stream()
                .map(ReservationCreationTxExecutor::toReservationSeatSnapshot)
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
