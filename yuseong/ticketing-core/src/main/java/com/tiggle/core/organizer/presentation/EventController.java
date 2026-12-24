package com.tiggle.core.organizer.presentation;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.organizer.application.EventDetail;
import com.tiggle.core.organizer.application.EventQueryService;
import com.tiggle.core.organizer.application.EventSummary;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventSearchCondition;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 비인증 포함 누구나 호출할 수 있는 공개 행사 조회 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventController implements EventControllerDocs {

    private final EventQueryService eventQueryService;

    @Override
    @GetMapping
    public PageResponse<EventSummaryResponse> searchEvents(
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) ScheduleStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        EventSearchCondition condition = new EventSearchCondition(category, from, to, status);
        PageResponse<EventSummary> summaries = eventQueryService.searchEvents(condition, page, size, sort);
        List<EventSummaryResponse> items =
                summaries.items().stream().map(EventSummaryResponse::from).toList();
        return new PageResponse<>(
                items,
                summaries.page(),
                summaries.size(),
                summaries.totalElements(),
                summaries.totalPages(),
                summaries.hasNext());
    }

    @Override
    @GetMapping("/{eventId}")
    public EventDetailResponse getEventDetail(@PathVariable Long eventId) {
        EventDetail detail = eventQueryService.getEventDetail(eventId);
        return EventDetailResponse.from(detail);
    }
}
