package com.tiggle.core.reservation.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** 구매자의 전체 예약 목록을 지정된 정렬과 페이지 기준으로 조회합니다. */
    Page<Reservation> findByMemberId(Long memberId, Pageable pageable);

    /** 구매자의 특정 상태 예약 목록을 복합 인덱스 순서에 맞춰 페이지네이션해 조회합니다. */
    Page<Reservation> findByMemberIdAndStatus(Long memberId, ReservationStatus status, Pageable pageable);

    /** 회원 탈퇴 시 진행 중인 예약의 존재 여부를 복합 인덱스 선두 컬럼(member_id, status)으로 확인합니다. */
    boolean existsByMemberIdAndStatusIn(Long memberId, Collection<ReservationStatus> statuses);

    /** 예약 상세 조회에서 N+1 쿼리 없이 좌석 스냅샷 목록까지 한 번에 로드하기 위해 LEFT JOIN FETCH로 조회합니다. */
    @Query("SELECT r FROM Reservation r LEFT JOIN FETCH r.seats WHERE r.id = :reservationId")
    Optional<Reservation> findWithSeatsById(@Param("reservationId") Long reservationId);

    /** 내 예약 목록에서 지연 로딩 N+1 없이 예약별 좌석 수를 구하기 위해 GROUP BY 한 번의 쿼리로 일괄 집계합니다. */
    @Query("""
            SELECT rs.reservation.id AS reservationId, COUNT(rs.id) AS seatCount
            FROM ReservationSeat rs
            WHERE rs.reservation.id IN :reservationIds
            GROUP BY rs.reservation.id
            """)
    List<ReservationSeatCount> countSeatsByReservationIds(@Param("reservationIds") Collection<Long> reservationIds);

    /** 예약별 좌석 수 집계 프로젝션입니다. */
    interface ReservationSeatCount {
        Long getReservationId();

        long getSeatCount();
    }
}
