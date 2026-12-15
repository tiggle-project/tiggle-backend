package com.tiggle.core.organizer.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeatGradeRepository extends JpaRepository<SeatGrade, Long> {

    List<SeatGrade> findByScheduleIdOrderByIdAsc(Long scheduleId);
}
