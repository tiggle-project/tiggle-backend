package com.tiggle.core.organizer.domain;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventScheduleRepository extends JpaRepository<EventSchedule, Long> {

    /** 단건 행사 상세 화면에 회차 일정을 표시하기 위해 해당 행사의 회차를 공연 일시 오름차순으로 조회합니다. */
    List<EventSchedule> findByEventIdOrderByPerformanceAtAsc(Long eventId);

    /** 주최자 내 행사 목록 조회 시 N+1 문제를 방지하기 위해 여러 행사의 회차를 공연 일시 오름차순으로 일괄 조회합니다. */
    List<EventSchedule> findByEventIdInOrderByPerformanceAtAsc(Collection<Long> eventIds);

    /** 행사 수정 가능 여부를 검증하기 위해 OPEN 또는 CLOSED 등 특정 상태의 회차가 존재하는지 확인합니다. */
    boolean existsByEventIdAndStatusIn(Long eventId, Collection<ScheduleStatus> statuses);

    /** 좌석 배치 일괄 교체 시 동시 교체 및 오픈 상태 전이 경합을 감지하기 위해 버전을 강제 증가시키며 조회합니다. */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT es FROM EventSchedule es WHERE es.id = :scheduleId")
    Optional<EventSchedule> findByIdWithOptimisticForceIncrement(@Param("scheduleId") Long scheduleId);
}
