package com.tiggle.core.reservation.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 설정 프로퍼티에서 좌석 선점의 활성 동시성 전략을 읽어 검증하는 설정 레코드입니다. */
@ConfigurationProperties(prefix = "tiggle.concurrency")
public record ConcurrencyProperties(ConcurrencyStrategy strategy) {

    public ConcurrencyProperties {
        if (strategy == null) {
            throw new IllegalArgumentException("tiggle.concurrency.strategy must not be null");
        }
    }
}
