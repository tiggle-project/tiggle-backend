package com.tiggle.core.organizer.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventScheduleRepository extends JpaRepository<EventSchedule, Long> {

    List<EventSchedule> findByEventIdOrderByPerformanceAtAsc(Long eventId);

    boolean existsByEventIdAndStatusIn(Long eventId, Collection<ScheduleStatus> statuses);
}
