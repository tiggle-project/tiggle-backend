package com.tiggle.core.organizer.domain;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** 공개 행사 목록 동적 검색을 수행하는 도메인 리포지토리 포트입니다. */
public interface EventSearchRepository {

    /** 공개 행사 목록 검색을 제공하기 위해 카테고리, 기간, 판매 상태 조건을 동적으로 조합해 행사 페이지를 조회합니다. */
    Page<Event> search(EventSearchCondition condition, Pageable pageable);
}
