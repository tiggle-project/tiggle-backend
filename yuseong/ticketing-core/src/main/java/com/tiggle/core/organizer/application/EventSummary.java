package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventCategory;
import java.time.Instant;
import lombok.Builder;

/** 공개 행사 목록 검색 결과 항목의 읽기 모델입니다. */
@Builder
public record EventSummary(
        Long id,
        String title,
        String venue,
        EventCategory category,
        Instant createdAt,
        Instant updatedAt,
        String thumbnailUrl,
        Instant earliestPerformanceAt) {}
