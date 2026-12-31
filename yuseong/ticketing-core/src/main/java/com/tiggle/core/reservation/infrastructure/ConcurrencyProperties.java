package com.tiggle.core.reservation.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 설정 프로퍼티에서 좌석 선점의 활성 동시성 전략과 세부 옵션을 읽어 검증하는 설정 레코드입니다. */
@ConfigurationProperties(prefix = "tiggle.concurrency")
public record ConcurrencyProperties(ConcurrencyStrategy strategy, Pessimistic pessimistic) {

    private static final Duration DEFAULT_PESSIMISTIC_LOCK_TIMEOUT = Duration.ofSeconds(3);

    public ConcurrencyProperties {
        if (strategy == null) {
            throw new IllegalArgumentException("tiggle.concurrency.strategy must not be null");
        }
        if (pessimistic == null) {
            pessimistic = new Pessimistic(DEFAULT_PESSIMISTIC_LOCK_TIMEOUT);
        }
    }

    /** 비관적 락 전략의 대기 시간 상한 설정입니다. */
    public record Pessimistic(Duration lockTimeout) {

        public Pessimistic {
            if (lockTimeout == null) {
                lockTimeout = DEFAULT_PESSIMISTIC_LOCK_TIMEOUT;
            }
            if (lockTimeout.toMillis() < 1L) {
                throw new IllegalArgumentException("tiggle.concurrency.pessimistic.lock-timeout must be at least 1ms");
            }
        }
    }
}
