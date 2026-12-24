package com.tiggle.core.organizer.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.organizer.application.OrganizerEventCommandService;
import com.tiggle.core.organizer.application.OrganizerEventQueryService;
import com.tiggle.core.organizer.application.OrganizerEventSummary;
import com.tiggle.core.organizer.domain.Event;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 주최자의 행사 등록, 수정 및 내 행사 목록 조회 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/organizer/events")
@RequiredArgsConstructor
public class OrganizerEventController implements OrganizerEventControllerDocs {

    private final OrganizerEventCommandService organizerEventCommandService;
    private final OrganizerEventQueryService organizerEventQueryService;

    @Override
    @GetMapping
    public PageResponse<OrganizerEventSummaryResponse> getMyEvents(
            @CurrentMemberId Long organizerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        PageResponse<OrganizerEventSummary> summaries =
                organizerEventQueryService.getMyEvents(organizerId, page, size, sort);
        List<OrganizerEventSummaryResponse> items = summaries.items().stream()
                .map(OrganizerEventSummaryResponse::from)
                .toList();
        return new PageResponse<>(
                items,
                summaries.page(),
                summaries.size(),
                summaries.totalElements(),
                summaries.totalPages(),
                summaries.hasNext());
    }

    @Override
    @PostMapping
    public ResponseEntity<EventResponse> createEvent(
            @CurrentMemberId Long organizerId, @Valid @RequestBody CreateEventRequest request) {
        Event created = organizerEventCommandService.createEvent(organizerId, request.toCommand());
        return ResponseEntity.created(URI.create("/api/v1/events/" + created.getId()))
                .body(EventResponse.from(created));
    }

    @Override
    @PatchMapping("/{eventId}")
    public EventResponse updateEvent(
            @CurrentMemberId Long organizerId,
            @PathVariable Long eventId,
            @Valid @RequestBody UpdateEventRequest request) {
        Event updated = organizerEventCommandService.updateEvent(organizerId, eventId, request.toCommand());
        return EventResponse.from(updated);
    }
}
