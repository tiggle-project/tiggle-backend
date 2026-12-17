package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.EventDetail;
import com.tiggle.core.organizer.application.EventQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 비인증 포함 누구나 호출할 수 있는 공개 행사 조회 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventController implements EventControllerDocs {

    private final EventQueryService eventQueryService;

    @Override
    @GetMapping("/{eventId}")
    public EventDetailResponse getEventDetail(@PathVariable Long eventId) {
        EventDetail detail = eventQueryService.getEventDetail(eventId);
        return EventDetailResponse.from(detail);
    }
}
