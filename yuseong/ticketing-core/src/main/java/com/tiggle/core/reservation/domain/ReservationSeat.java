package com.tiggle.core.reservation.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "reservation_seats")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationSeat extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    // organizer 도메인과의 결합을 피하기 위해 Seat 직접 연관 대신 식별자만 간접 참조합니다.
    @Column(name = "seat_id", nullable = false)
    private Long seatId;

    @Column(name = "section", nullable = false, length = 50)
    private String section;

    @Column(name = "row_label", nullable = false, length = 20)
    private String rowLabel;

    @Column(name = "seat_number", nullable = false, length = 20)
    private String seatNumber;

    @Column(name = "seat_grade_name", nullable = false, length = 50)
    private String seatGradeName;

    @Column(name = "price", nullable = false)
    private int price;

    private ReservationSeat(Reservation reservation, ReservationSeatSnapshot snapshot) {
        this.reservation = Objects.requireNonNull(reservation, "reservation must not be null");
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        this.seatId = snapshot.seatId();
        this.section = snapshot.section();
        this.rowLabel = snapshot.rowLabel();
        this.seatNumber = snapshot.seatNumber();
        this.seatGradeName = snapshot.seatGradeName();
        this.price = snapshot.price();
    }

    /** 애그리게이트 루트인 Reservation 내부에서만 자식 좌석 엔티티를 생성하도록 강제하기 위해 패키지 전용 팩토리를 제공합니다. */
    static ReservationSeat from(Reservation reservation, ReservationSeatSnapshot snapshot) {
        return new ReservationSeat(reservation, snapshot);
    }
}
