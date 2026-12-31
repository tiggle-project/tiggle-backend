package com.tiggle.core.organizer.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    /** 단일 회차의 좌석 배치 구성을 확인하기 위해 배정된 좌석 목록을 식별자 오름차순으로 조회합니다. */
    List<Seat> findByScheduleIdOrderByIdAsc(Long scheduleId);

    /** 회차 좌석 조회 시 기존 복합 유니크 인덱스 순서를 그대로 활용하기 위해 구역과 열과 좌석 번호 오름차순으로 좌석을 조회합니다. */
    List<Seat> findByScheduleIdOrderBySectionAscRowLabelAscSeatNumberAsc(Long scheduleId);

    /** 좌석 선점과 해제 시 회차 소속 여부와 좌표 사전순 정렬을 한 번의 쿼리로 보장하기 위해 회차와 좌석 식별자 목록으로 조회합니다. */
    List<Seat> findByScheduleIdAndIdInOrderBySectionAscRowLabelAscSeatNumberAsc(Long scheduleId, Collection<Long> ids);

    /** 다중 좌석 비관적 락의 교착 상태를 막기 위해 회차 소속 좌석을 식별자 오름차순으로 정렬해 쓰기 잠금으로 조회합니다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.scheduleId = :scheduleId AND s.id IN :ids ORDER BY s.id ASC")
    List<Seat> findByScheduleIdAndIdInOrderByIdAscForUpdate(
            @Param("scheduleId") Long scheduleId, @Param("ids") Collection<Long> ids);

    /**
     * 제어 없음(NONE) 전략이 @Version 도입 이후에도 더티 체킹 충돌 없이 기준선 초과 판매를 재현할 수 있도록
     * 버전 검사를 생략한 JPQL 일괄 업데이트로 좌석을 HELD 상태로 전환합니다.
     */
    @Modifying(flushAutomatically = false, clearAutomatically = false)
    @Query("""
            UPDATE Seat s
            SET s.status = com.tiggle.core.organizer.domain.SeatStatus.HELD, s.updatedAt = :updatedAt
            WHERE s.scheduleId = :scheduleId AND s.id IN :ids
            """)
    int markSeatsHeldWithoutVersionCheck(
            @Param("scheduleId") Long scheduleId,
            @Param("ids") Collection<Long> ids,
            @Param("updatedAt") Instant updatedAt);

    /** 좌석 배치 일괄 교체 시 외래 키 제약을 지키기 위해 등급 삭제보다 먼저 기존 좌석을 일괄 삭제합니다. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM Seat s WHERE s.scheduleId = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") Long scheduleId);

    /** 주최자 내 행사 목록에서 N+1 없이 회차별 총 좌석 수와 선점 및 판매 좌석 수를 구하기 위해 상태별 좌석 수를 일괄 집계합니다. */
    @Query("""
            SELECT s.scheduleId AS scheduleId, s.status AS status, COUNT(s.id) AS seatCount
            FROM Seat s
            WHERE s.scheduleId IN :scheduleIds
            GROUP BY s.scheduleId, s.status
            """)
    List<ScheduleSeatStatusCount> countByScheduleIdsGroupByStatus(@Param("scheduleIds") Collection<Long> scheduleIds);

    /** 공개 행사 상세 조회에서 N+1 없이 회차와 좌석 등급별 좌석 수를 구하기 위해 GROUP BY 한 번의 쿼리로 일괄 집계합니다. */
    @Query("""
            SELECT s.scheduleId AS scheduleId, s.seatGradeId AS seatGradeId, COUNT(s.id) AS seatCount
            FROM Seat s
            WHERE s.scheduleId IN :scheduleIds
            GROUP BY s.scheduleId, s.seatGradeId
            """)
    List<SeatGradeSeatCount> countByScheduleIdsAndSeatGrade(@Param("scheduleIds") Collection<Long> scheduleIds);

    /** 회차와 좌석 상태별 좌석 수 집계 프로젝션입니다. */
    interface ScheduleSeatStatusCount {
        Long getScheduleId();

        SeatStatus getStatus();

        long getSeatCount();
    }

    /** 회차와 좌석 등급별 좌석 수 집계 프로젝션입니다. */
    interface SeatGradeSeatCount {
        Long getScheduleId();

        Long getSeatGradeId();

        long getSeatCount();
    }
}
