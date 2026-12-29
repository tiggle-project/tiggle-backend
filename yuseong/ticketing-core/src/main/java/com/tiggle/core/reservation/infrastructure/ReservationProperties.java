package com.tiggle.core.reservation.infrastructure;

import com.tiggle.core.reservation.application.ReservationPolicy;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 설정 프로퍼티에서 예약 선점 유지 시간과 1회 최대 좌석 수를 읽어 검증하는 정책 구현체입니다. */
@ConfigurationProperties(prefix = "tiggle.reservation")
public record ReservationProperties(Duration holdDuration, int maxSeatsPerReservation) implements ReservationPolicy {

    public ReservationProperties {
        if (holdDuration == null || holdDuration.isZero() || holdDuration.isNegative()) {
            throw new IllegalArgumentException("tiggle.reservation.hold-duration must be positive");
        }
        if (maxSeatsPerReservation < 1) {
            throw new IllegalArgumentException("tiggle.reservation.max-seats-per-reservation must be at least 1");
        }
    }
}
