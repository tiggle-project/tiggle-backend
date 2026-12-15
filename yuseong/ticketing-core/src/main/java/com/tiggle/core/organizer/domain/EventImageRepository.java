package com.tiggle.core.organizer.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventImageRepository extends JpaRepository<EventImage, Long> {

    List<EventImage> findByEventIdOrderByIdAsc(Long eventId);

    long countByEventId(Long eventId);
}
