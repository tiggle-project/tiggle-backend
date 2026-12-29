package com.tiggle.core.reservation.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "reservations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation extends BaseTimeEntity {

    public static final int DEFAULT_MAX_SEATS = 4;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // auth 도메인과의 결합을 피하기 위해 Member 직접 연관 대신 식별자만 간접 참조합니다.
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    // organizer 도메인과의 결합을 피하기 위해 EventSchedule 직접 연관 대신 식별자만 간접 참조합니다.
    @Column(name = "schedule_id", nullable = false)
    private Long scheduleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "expired_at")
    private Instant expiredAt;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("section ASC, rowLabel ASC, seatNumber ASC")
    private List<ReservationSeat> seats = new ArrayList<>();

    @Builder
    private Reservation(
            Long memberId,
            Long scheduleId,
            List<ReservationSeatSnapshot> seatSnapshots,
            Instant now,
            Instant expiresAt,
            Integer maxSeats) {
        this.memberId = Objects.requireNonNull(memberId, "memberId must not be null");
        this.scheduleId = Objects.requireNonNull(scheduleId, "scheduleId must not be null");
        int resolvedMaxSeats = resolveMaxSeats(maxSeats);
        validateExpiration(now, expiresAt);
        List<ReservationSeatSnapshot> validatedSnapshots = validateSeatSnapshots(seatSnapshots, resolvedMaxSeats);
        this.status = ReservationStatus.PENDING;
        this.expiresAt = expiresAt;
        this.totalAmount = calculateTotalAmount(validatedSnapshots);
        for (ReservationSeatSnapshot snapshot : validatedSnapshots) {
            this.seats.add(ReservationSeat.from(this, snapshot));
        }
    }

    /** 외부에서 애그리게이트 내부 컬렉션을 직접 변조하는 것을 막기 위해 읽기 전용 뷰를 반환합니다. */
    public List<ReservationSeat> getSeats() {
        return Collections.unmodifiableList(this.seats);
    }

    public void validateOwner(Long requesterId) {
        if (requesterId == null || !this.memberId.equals(requesterId)) {
            throw new BusinessException(ReservationErrorCode.ACCESS_DENIED);
        }
    }

    /** M1-3 단계에서 만료 스위퍼 없이도 수동 취소로 좌석을 해제하기 위해 PENDING 상태 여부만 검증하고 취소합니다. */
    public void cancel(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status != ReservationStatus.PENDING) {
            throw new BusinessException(ReservationErrorCode.CANCEL_NOT_ALLOWED);
        }
        this.status = ReservationStatus.CANCELED;
        this.canceledAt = now;
    }

    /** 마감 시각 이전의 조기 만료를 차단하기 위해 PENDING 상태와 만료 시각 도래 여부를 함께 검증하고 만료합니다. */
    public void expire(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status != ReservationStatus.PENDING || now.isBefore(this.expiresAt)) {
            throw new BusinessException(ReservationErrorCode.INVALID_STATUS_TRANSITION);
        }
        this.status = ReservationStatus.EXPIRED;
        this.expiredAt = now;
    }

    /** 만료 스위퍼 지연 구간에서도 만료된 선점이 확정되는 것을 막기 위해 PENDING 상태와 마감 시각 미만 여부를 함께 검증합니다. */
    public void confirm(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (this.status == ReservationStatus.EXPIRED) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_EXPIRED);
        }
        if (this.status != ReservationStatus.PENDING) {
            throw new BusinessException(ReservationErrorCode.INVALID_STATUS_TRANSITION);
        }
        if (!now.isBefore(this.expiresAt)) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_EXPIRED);
        }
        this.status = ReservationStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    private static int resolveMaxSeats(Integer maxSeats) {
        int resolved = maxSeats == null ? DEFAULT_MAX_SEATS : maxSeats;
        if (resolved < 1) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "최대 선택 좌석 수는 1석 이상이어야 합니다.");
        }
        return resolved;
    }

    private static void validateExpiration(Instant now, Instant expiresAt) {
        if (now == null || expiresAt == null || !expiresAt.isAfter(now)) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "예약 만료 시각은 생성 기준 시각 이후여야 합니다.");
        }
    }

    private static List<ReservationSeatSnapshot> validateSeatSnapshots(
            List<ReservationSeatSnapshot> seatSnapshots, int maxSeats) {
        if (seatSnapshots == null || seatSnapshots.isEmpty()) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "예약할 좌석은 최소 1석 이상 선택해야 합니다.");
        }
        if (seatSnapshots.size() > maxSeats) {
            throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "한 번에 최대 " + maxSeats + "석까지만 선택할 수 있습니다.");
        }
        Set<Long> seenSeatIds = new HashSet<>(seatSnapshots.size());
        for (ReservationSeatSnapshot snapshot : seatSnapshots) {
            if (snapshot == null) {
                throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "좌석 스냅샷 항목은 비어 있을 수 없습니다.");
            }
            if (!seenSeatIds.add(snapshot.seatId())) {
                throw new BusinessException(ReservationErrorCode.INVALID_INPUT, "중복된 좌석은 함께 예약할 수 없습니다.");
            }
        }
        return seatSnapshots;
    }

    private static long calculateTotalAmount(List<ReservationSeatSnapshot> seatSnapshots) {
        long total = 0L;
        for (ReservationSeatSnapshot snapshot : seatSnapshots) {
            total = Math.addExact(total, snapshot.price());
        }
        return total;
    }
}
