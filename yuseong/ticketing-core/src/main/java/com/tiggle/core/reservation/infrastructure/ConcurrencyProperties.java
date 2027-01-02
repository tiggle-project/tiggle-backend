package com.tiggle.core.reservation.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 설정 프로퍼티에서 좌석 선점의 활성 동시성 전략과 세부 옵션을 읽어 검증하는 설정 레코드입니다. */
@ConfigurationProperties(prefix = "tiggle.concurrency")
public record ConcurrencyProperties(ConcurrencyStrategy strategy, Pessimistic pessimistic, Optimistic optimistic) {

    private static final Duration DEFAULT_PESSIMISTIC_LOCK_TIMEOUT = Duration.ofSeconds(3);
    private static final int DEFAULT_OPTIMISTIC_MAX_RETRIES = 3;
    private static final Duration DEFAULT_OPTIMISTIC_INITIAL_BACKOFF = Duration.ofMillis(20);
    private static final Duration DEFAULT_OPTIMISTIC_MAX_BACKOFF = Duration.ofSeconds(1);

    public ConcurrencyProperties {
        if (strategy == null) {
            throw new IllegalArgumentException("tiggle.concurrency.strategy must not be null");
        }
        if (pessimistic == null) {
            pessimistic = new Pessimistic(DEFAULT_PESSIMISTIC_LOCK_TIMEOUT);
        }
        if (optimistic == null) {
            optimistic = new Optimistic(
                    DEFAULT_OPTIMISTIC_MAX_RETRIES, DEFAULT_OPTIMISTIC_INITIAL_BACKOFF, DEFAULT_OPTIMISTIC_MAX_BACKOFF);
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

    /** 낙관적 락 전략의 재시도 횟수와 백오프 대기 시간 설정입니다. */
    public record Optimistic(Integer maxRetries, Duration initialBackoff, Duration maxBackoff) {

        public Optimistic {
            if (maxRetries == null) {
                maxRetries = DEFAULT_OPTIMISTIC_MAX_RETRIES;
            }
            if (initialBackoff == null) {
                initialBackoff = DEFAULT_OPTIMISTIC_INITIAL_BACKOFF;
            }
            if (maxBackoff == null) {
                maxBackoff = DEFAULT_OPTIMISTIC_MAX_BACKOFF;
            }
            if (maxRetries < 0) {
                throw new IllegalArgumentException("tiggle.concurrency.optimistic.max-retries must be at least 0");
            }
            if (initialBackoff.toMillis() < 1L) {
                throw new IllegalArgumentException(
                        "tiggle.concurrency.optimistic.initial-backoff must be at least 1ms");
            }
            if (maxBackoff.compareTo(initialBackoff) < 0) {
                throw new IllegalArgumentException(
                        "tiggle.concurrency.optimistic.max-backoff must be greater than or equal to initial-backoff");
            }
        }
    }
}
