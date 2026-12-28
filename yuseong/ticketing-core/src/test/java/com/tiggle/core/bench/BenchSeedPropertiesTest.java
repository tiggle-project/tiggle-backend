package com.tiggle.core.bench;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BenchSeedPropertiesTest {

    @Test
    @DisplayName("HOT 분포에서 모든 경계 조건을 충족하면 설정 객체가 생성된다")
    void createHotPropertiesSuccessfully() {
        BenchSeedProperties properties = BenchSeedProperties.builder()
                .autoRun(true)
                .distribution(BenchDistribution.HOT)
                .buyerCount(1000)
                .totalSeats(10000)
                .hotAvailableSeats(10)
                .batchSize(500)
                .outputFile("build/bench-seed.json")
                .build();

        assertThat(properties.distribution()).isEqualTo(BenchDistribution.HOT);
        assertThat(properties.hasOutputFile()).isTrue();
    }

    @Test
    @DisplayName("SPREAD 분포에서는 hotAvailableSeats가 totalSeats 이상이어도 생성이 허용된다")
    void createSpreadPropertiesIgnoresHotAvailableSeatsLimit() {
        BenchSeedProperties properties = BenchSeedProperties.builder()
                .autoRun(false)
                .distribution(BenchDistribution.SPREAD)
                .buyerCount(20)
                .totalSeats(8)
                .hotAvailableSeats(10)
                .batchSize(100)
                .outputFile("   ")
                .build();

        assertThat(properties.distribution()).isEqualTo(BenchDistribution.SPREAD);
        assertThat(properties.hasOutputFile()).isFalse();
    }

    @Test
    @DisplayName("distribution이 null이면 예외가 발생한다")
    void rejectNullDistribution() {
        assertThatThrownBy(() -> BenchSeedProperties.builder()
                        .autoRun(true)
                        .distribution(null)
                        .buyerCount(10)
                        .totalSeats(100)
                        .hotAvailableSeats(5)
                        .batchSize(50)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("distribution");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("buyerCount가 1 미만이면 예외가 발생한다")
    void rejectInvalidBuyerCount(int buyerCount) {
        assertThatThrownBy(() -> BenchSeedProperties.builder()
                        .autoRun(true)
                        .distribution(BenchDistribution.SPREAD)
                        .buyerCount(buyerCount)
                        .totalSeats(100)
                        .hotAvailableSeats(5)
                        .batchSize(50)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("buyer-count");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("totalSeats가 1 미만이면 예외가 발생한다")
    void rejectInvalidTotalSeats(int totalSeats) {
        assertThatThrownBy(() -> BenchSeedProperties.builder()
                        .autoRun(true)
                        .distribution(BenchDistribution.SPREAD)
                        .buyerCount(10)
                        .totalSeats(totalSeats)
                        .hotAvailableSeats(5)
                        .batchSize(50)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("total-seats");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("batchSize가 1 미만이면 예외가 발생한다")
    void rejectInvalidBatchSize(int batchSize) {
        assertThatThrownBy(() -> BenchSeedProperties.builder()
                        .autoRun(true)
                        .distribution(BenchDistribution.SPREAD)
                        .buyerCount(10)
                        .totalSeats(100)
                        .hotAvailableSeats(5)
                        .batchSize(batchSize)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("batch-size");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 100, 101})
    @DisplayName("HOT 분포에서 hotAvailableSeats가 1 미만이거나 totalSeats 이상이면 예외가 발생한다")
    void rejectInvalidHotAvailableSeats(int hotAvailableSeats) {
        assertThatThrownBy(() -> BenchSeedProperties.builder()
                        .autoRun(true)
                        .distribution(BenchDistribution.HOT)
                        .buyerCount(10)
                        .totalSeats(100)
                        .hotAvailableSeats(hotAvailableSeats)
                        .batchSize(50)
                        .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hot-available-seats");
    }
}
