package com.tiggle.core.organizer.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventScheduleRepository extends JpaRepository<EventSchedule, Long> {

    /** 단건 행사 상세 화면에 회차 일정을 표시하기 위해 해당 행사의 회차를 공연 일시 오름차순으로 조회합니다. */
    List<EventSchedule> findByEventIdOrderByPerformanceAtAsc(Long eventId);

    /** 주최자 내 행사 목록 조회 시 N+1 문제를 방지하기 위해 여러 행사의 회차를 공연 일시 오름차순으로 일괄 조회합니다. */
    List<EventSchedule> findByEventIdInOrderByPerformanceAtAsc(Collection<Long> eventIds);

    /** 공개 행사 목록 요약 카드에 대표 공연 일시를 표시하기 위해 여러 행사의 가장 빠른 공연 일시를 일괄 집계합니다. */
    @Query("SELECT es.eventId AS eventId, MIN(es.performanceAt) AS earliestPerformanceAt "
            + "FROM EventSchedule es "
            + "WHERE es.eventId IN :eventIds "
            + "GROUP BY es.eventId")
    List<EventEarliestPerformance> findEarliestPerformanceAtByEventIds(@Param("eventIds") Collection<Long> eventIds);

    /** 행사 수정 가능 여부를 검증하기 위해 OPEN 또는 CLOSED 등 특정 상태의 회차가 존재하는지 확인합니다. */
    boolean existsByEventIdAndStatusIn(Long eventId, Collection<ScheduleStatus> statuses);

    /** 예매 오픈 시각이 도래한 직후의 스케줄러 지연 구간에도 행사 수정을 차단하기 위해 수정 불가 상태이거나 오픈 시각이 도래한 회차가 있는지 확인합니다. */
    @Query("SELECT CASE WHEN COUNT(es.id) > 0 THEN true ELSE false END FROM EventSchedule es "
            + "WHERE es.eventId = :eventId "
            + "AND (es.status IN :statuses OR es.salesOpenAt <= :now)")
    boolean existsNonModifiableSchedule(
            @Param("eventId") Long eventId,
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("now") Instant now);

    /** 좌석 배치 일괄 교체 시 동시 교체 및 오픈 상태 전이 경합을 감지하기 위해 버전을 강제 증가시키며 조회합니다. */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT es FROM EventSchedule es WHERE es.id = :scheduleId")
    Optional<EventSchedule> findByIdWithOptimisticForceIncrement(@Param("scheduleId") Long scheduleId);

    /** 회차마다 독립된 트랜잭션으로 예매를 자동으로 오픈하기 위해 오픈 시각이 도래하고 마감 전인 SCHEDULED 회차의 ID 목록을 단일 id 커서 기준으로 조회합니다. */
    @Query("SELECT es.id FROM EventSchedule es "
            + "WHERE es.status = :status "
            + "AND es.salesOpenAt <= :now "
            + "AND es.salesCloseAt > :now "
            + "AND es.id > :lastId "
            + "ORDER BY es.id ASC")
    List<Long> findIdsToOpen(
            @Param("status") ScheduleStatus status,
            @Param("now") Instant now,
            @Param("lastId") Long lastId,
            Pageable pageable);

    /** 회차마다 독립된 트랜잭션으로 예매를 자동으로 마감하기 위해 마감 시각이 도래한 SCHEDULED 또는 OPEN 회차의 ID 목록을 단일 id 커서 기준으로 조회합니다. */
    @Query("SELECT es.id FROM EventSchedule es "
            + "WHERE es.status IN :statuses "
            + "AND es.salesCloseAt <= :now "
            + "AND es.id > :lastId "
            + "ORDER BY es.id ASC")
    List<Long> findIdsToClose(
            @Param("statuses") Collection<ScheduleStatus> statuses,
            @Param("now") Instant now,
            @Param("lastId") Long lastId,
            Pageable pageable);

    /** 행사별 가장 빠른 공연 일시 집계 프로젝션입니다. */
    interface EventEarliestPerformance {
        Long getEventId();

        Instant getEarliestPerformanceAt();
    }
}
