package com.tiggle.core.organizer.domain;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventImageRepository extends JpaRepository<EventImage, Long> {

    /** 공개 행사 상세 화면에 이미지를 노출하기 위해 행사에 연결된 이미지를 등록 순서(id 오름차순)로 조회합니다. */
    List<EventImage> findByEventIdOrderByIdAsc(Long eventId);

    /** 공개 행사 목록 조회 시 N+1 문제를 방지하기 위해 여러 행사의 이미지를 등록 순서(id 오름차순)로 일괄 조회합니다. */
    List<EventImage> findByEventIdInOrderByIdAsc(Collection<Long> eventIds);

    /** 행사 이미지 업로드 시 행사당 최대 등록 개수 제한(5장)을 검증하기 위해 현재 이미지 수를 집계합니다. */
    long countByEventId(Long eventId);

    /** 동일 객체 키의 중복 등록을 사전에 차단하기 위해 이미 등록된 객체 키인지 확인합니다. */
    boolean existsByObjectKey(String objectKey);
}
