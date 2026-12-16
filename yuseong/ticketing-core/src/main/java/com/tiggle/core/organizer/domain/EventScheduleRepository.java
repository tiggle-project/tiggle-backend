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

    List<EventSchedule> findByEventIdOrderByPerformanceAtAsc(Long eventId);

    boolean existsByEventIdAndStatusIn(Long eventId, Collection<ScheduleStatus> statuses);

    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT es FROM EventSchedule es WHERE es.id = :scheduleId")
    Optional<EventSchedule> findByIdWithOptimisticForceIncrement(@Param("scheduleId") Long scheduleId);
}
