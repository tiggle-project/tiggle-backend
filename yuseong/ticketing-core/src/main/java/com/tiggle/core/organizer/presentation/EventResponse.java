package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import java.time.Instant;
import java.util.Objects;

/** 행사 등록 및 수정 응답 본문을 표현하는 DTO입니다. */
public record EventResponse(
        Long id,
        Long organizerId,
        String title,
        String description,
        String venue,
        EventCategory category,
        Instant createdAt,
        Instant updatedAt) {

    public static EventResponse from(Event event) {
        Objects.requireNonNull(event, "event must not be null");
        return new EventResponse(
                event.getId(),
                event.getOrganizerId(),
                event.getTitle(),
                event.getDescription(),
                event.getVenue(),
                event.getCategory(),
                event.getCreatedAt(),
                event.getUpdatedAt());
    }
}
