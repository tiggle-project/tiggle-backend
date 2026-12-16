package com.tiggle.core.organizer.application;

import java.time.Instant;

/** 회차 등록 유스케이스 입력을 전달하는 애플리케이션 명령입니다. */
public record CreateScheduleCommand(Instant performanceAt, Instant salesOpenAt, Instant salesCloseAt) {}
