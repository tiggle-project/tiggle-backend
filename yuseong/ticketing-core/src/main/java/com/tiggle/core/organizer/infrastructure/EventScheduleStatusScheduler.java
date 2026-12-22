package com.tiggle.core.organizer.infrastructure;

import com.tiggle.core.organizer.application.EventScheduleStatusTransitionService;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 예매 오픈 및 마감 자동 전환 작업을 주기적으로 실행하는 스케줄러 어댑터입니다.
 * 다중 인스턴스 환경에서의 중복 실행을 막기 위해 PostgreSQL JDBC 기반 ShedLock 분산 잠금을 적용합니다.
 */
@Component
@RequiredArgsConstructor
public class EventScheduleStatusScheduler {

    public static final String LOCK_NAME = "event_schedule_status_transition";

    private final EventScheduleStatusTransitionService transitionService;

    @Scheduled(cron = "${tiggle.scheduler.schedule-status.cron:0 * * * * *}", zone = "UTC")
    @SchedulerLock(
            name = LOCK_NAME,
            lockAtMostFor = "${tiggle.scheduler.schedule-status.lock-at-most-for:PT50S}",
            lockAtLeastFor = "${tiggle.scheduler.schedule-status.lock-at-least-for:PT10S}")
    public void transitionDueSchedules() {
        transitionService.transitionDueSchedules();
    }
}
