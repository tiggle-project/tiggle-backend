package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.ScheduleSeatQueryService;
import com.tiggle.core.organizer.application.ScheduleSeats;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 인증된 사용자의 회차 좌석 조회 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
public class ScheduleController implements ScheduleControllerDocs {

    private final ScheduleSeatQueryService scheduleSeatQueryService;

    @Override
    @GetMapping("/{scheduleId}/seats")
    public ScheduleSeatsResponse getScheduleSeats(@PathVariable Long scheduleId) {
        ScheduleSeats scheduleSeats = scheduleSeatQueryService.getScheduleSeats(scheduleId);
        return ScheduleSeatsResponse.from(scheduleSeats);
    }
}
