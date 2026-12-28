package com.tiggle.core.reservation.domain;

import java.util.Set;

public enum ReservationStatus {
    PENDING,
    CONFIRMED,
    EXPIRED,
    CANCELED;

    private static final Set<ReservationStatus> ACTIVE_STATUSES = Set.of(PENDING, CONFIRMED);

    /** 회원 탈퇴를 차단하는 진행 중인 예약 상태 집합을 반환합니다. */
    public static Set<ReservationStatus> activeStatuses() {
        return ACTIVE_STATUSES;
    }
}
