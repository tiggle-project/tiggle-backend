package com.tiggle.core.organizer.application;

import java.time.Instant;
import lombok.Builder;

/** 회차 등록 유스케이스 입력을 전달하는 애플리케이션 명령입니다. */
@Builder
public record CreateScheduleCommand(
        Long organizerId, Long eventId, Instant performanceAt, Instant salesOpenAt, Instant salesCloseAt) {}
