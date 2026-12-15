package com.tiggle.core.organizer.domain;

public enum ScheduleStatus {
    SCHEDULED, // 예정됨을 의미합니다. (예매 시작 전)
    OPEN, // 진행 중임을 의미합니다.
    CLOSED // 마감됐음을 의미합니다.
}
