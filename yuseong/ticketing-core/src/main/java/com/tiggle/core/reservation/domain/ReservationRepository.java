package com.tiggle.core.reservation.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** 예약 상세 조회에서 N+1 쿼리 없이 좌석 스냅샷 목록까지 한 번에 로드하기 위해 LEFT JOIN FETCH로 조회합니다. */
    @Query("SELECT r FROM Reservation r LEFT JOIN FETCH r.seats WHERE r.id = :reservationId")
    Optional<Reservation> findWithSeatsById(@Param("reservationId") Long reservationId);
}
