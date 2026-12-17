package com.tiggle.core.organizer.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {

    /** 주최자 내 행사 목록을 제공하기 위해 소유 주최자의 행사를 페이지네이션 및 정렬 조건으로 조회합니다. */
    Page<Event> findByOrganizerId(Long organizerId, Pageable pageable);
}
