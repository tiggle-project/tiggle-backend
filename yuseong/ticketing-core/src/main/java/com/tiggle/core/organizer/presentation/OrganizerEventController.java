package com.tiggle.core.organizer.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.organizer.application.OrganizerEventService;
import com.tiggle.core.organizer.domain.Event;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주최자의 행사 등록과 부분 수정 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/organizer/events")
@RequiredArgsConstructor
public class OrganizerEventController implements OrganizerEventControllerDocs {

    private final OrganizerEventService organizerEventService;

    @Override
    @PostMapping
    public ResponseEntity<EventResponse> createEvent(
            @CurrentMemberId Long organizerId, @Valid @RequestBody CreateEventRequest request) {
        Event created = organizerEventService.createEvent(organizerId, request.toCommand());
        return ResponseEntity.created(URI.create("/api/v1/events/" + created.getId()))
                .body(EventResponse.from(created));
    }

    @Override
    @PatchMapping("/{eventId}")
    public EventResponse updateEvent(
            @CurrentMemberId Long organizerId,
            @PathVariable Long eventId,
            @Valid @RequestBody UpdateEventRequest request) {
        Event updated = organizerEventService.updateEvent(organizerId, eventId, request.toCommand());
        return EventResponse.from(updated);
    }
}
