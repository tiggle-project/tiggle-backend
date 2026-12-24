package com.tiggle.core.organizer.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatGradeRepository extends JpaRepository<SeatGrade, Long> {

    /** 단일 회차의 좌석 등급 구성을 확인하기 위해 해당 회차의 좌석 등급을 식별자 오름차순으로 조회합니다. */
    List<SeatGrade> findByScheduleIdOrderByIdAsc(Long scheduleId);

    /** 공개 행사 상세 조회 시 N+1 문제를 방지하기 위해 여러 회차의 좌석 등급을 식별자 오름차순으로 일괄 조회합니다. */
    List<SeatGrade> findByScheduleIdInOrderByIdAsc(Collection<Long> scheduleIds);

    /** 좌석 배치 일괄 교체 시 영속성 컨텍스트의 회차 낙관적 락을 유지하기 위해 기존 등급을 일괄 삭제합니다. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM SeatGrade sg WHERE sg.scheduleId = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") Long scheduleId);
}
