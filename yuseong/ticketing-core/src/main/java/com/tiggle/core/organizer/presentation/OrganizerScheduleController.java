package com.tiggle.core.organizer.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.organizer.application.OrganizerScheduleService;
import com.tiggle.core.organizer.application.SeatLayoutSummary;
import com.tiggle.core.organizer.domain.EventSchedule;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주최자의 회차 등록과 좌석 배치 일괄 등록 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/organizer")
@RequiredArgsConstructor
public class OrganizerScheduleController implements OrganizerScheduleControllerDocs {

    private final OrganizerScheduleService organizerScheduleService;

    @Override
    @PostMapping("/events/{eventId}/schedules")
    public ResponseEntity<ScheduleResponse> createSchedule(
            @CurrentMemberId Long organizerId,
            @PathVariable Long eventId,
            @Valid @RequestBody CreateScheduleRequest request) {
        EventSchedule created = organizerScheduleService.createSchedule(organizerId, eventId, request.toCommand());
        return ResponseEntity.created(URI.create("/api/v1/events/" + created.getEventId()))
                .body(ScheduleResponse.from(created));
    }

    @Override
    @PutMapping("/schedules/{scheduleId}/seats")
    public SeatLayoutResponse replaceSeatLayout(
            @CurrentMemberId Long organizerId,
            @PathVariable Long scheduleId,
            @Valid @RequestBody ReplaceSeatLayoutRequest request) {
        SeatLayoutSummary summary =
                organizerScheduleService.replaceSeatLayout(organizerId, scheduleId, request.toCommand());
        return SeatLayoutResponse.from(summary);
    }
}
