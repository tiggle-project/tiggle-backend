package com.tiggle.core.organizer.domain;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatGradeRepository extends JpaRepository<SeatGrade, Long> {

    List<SeatGrade> findByScheduleIdOrderByIdAsc(Long scheduleId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM SeatGrade sg WHERE sg.scheduleId = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") Long scheduleId);
}
