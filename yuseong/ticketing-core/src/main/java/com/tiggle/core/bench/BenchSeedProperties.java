package com.tiggle.core.bench;

import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 설정 프로퍼티에서 측정용 데이터 시더의 분포와 규모 옵션을 읽어 검증하는 불변 설정입니다. */
@Builder
@ConfigurationProperties(prefix = "tiggle.bench.seed")
public record BenchSeedProperties(
        boolean autoRun,
        BenchDistribution distribution,
        int buyerCount,
        int totalSeats,
        int hotAvailableSeats,
        int batchSize,
        String outputFile) {

    public BenchSeedProperties {
        if (distribution == null) {
            throw new IllegalArgumentException("tiggle.bench.seed.distribution must not be null");
        }
        if (buyerCount < 1) {
            throw new IllegalArgumentException("tiggle.bench.seed.buyer-count must be at least 1");
        }
        if (totalSeats < 1) {
            throw new IllegalArgumentException("tiggle.bench.seed.total-seats must be at least 1");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("tiggle.bench.seed.batch-size must be at least 1");
        }
        if (distribution == BenchDistribution.HOT && (hotAvailableSeats < 1 || hotAvailableSeats >= totalSeats)) {
            throw new IllegalArgumentException(
                    "tiggle.bench.seed.hot-available-seats must be between 1 and totalSeats - 1 for HOT distribution");
        }
    }

    /** JSON 매니페스트 파일을 저장할 경로가 지정되어 있는지 확인합니다. */
    public boolean hasOutputFile() {
        return outputFile != null && !outputFile.isBlank();
    }
}
