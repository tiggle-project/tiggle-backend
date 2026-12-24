package com.tiggle.core.organizer.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long> {

    /** 주최자 내 행사 목록을 제공하기 위해 소유 주최자의 행사를 페이지네이션 및 정렬 조건으로 조회합니다. */
    Page<Event> findByOrganizerId(Long organizerId, Pageable pageable);

    /** 이미지 5장 제한의 동시 등록 경합과 행사 수정 및 예매 오픈 사이의 TOCTOU 경합을 감지하기 위해 버전을 강제 증가시키며 조회합니다. */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("SELECT e FROM Event e WHERE e.id = :eventId")
    Optional<Event> findByIdWithOptimisticForceIncrement(@Param("eventId") Long eventId);
}
