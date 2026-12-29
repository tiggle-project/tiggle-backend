package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 행사 등록과 수정 결과를 엔티티 노출 없이 프레젠테이션 계층으로 전달하는 불변 결과입니다. */
@Builder
public record EventResult(
        Long id,
        Long organizerId,
        String title,
        String description,
        String venue,
        EventCategory category,
        Instant createdAt,
        Instant updatedAt) {

    public static EventResult from(Event event) {
        Objects.requireNonNull(event, "event must not be null");
        return EventResult.builder()
                .id(event.getId())
                .organizerId(event.getOrganizerId())
                .title(event.getTitle())
                .description(event.getDescription())
                .venue(event.getVenue())
                .category(event.getCategory())
                .createdAt(event.getCreatedAt())
                .updatedAt(event.getUpdatedAt())
                .build();
    }
}
