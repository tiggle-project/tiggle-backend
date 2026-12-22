package com.tiggle.core.organizer.application;

/** 예매 오픈 및 마감 자동 전환 1회 실행의 집계 결과입니다. */
public record ScheduleStatusTransitionResult(int openedCount, int closedCount, int failedCount) {}
