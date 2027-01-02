package com.tiggle.core.reservation.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.tiggle.core.organizer.api.SeatHoldLockMode;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCreationTxExecutor;
import com.tiggle.core.reservation.application.ReservationSeatHoldStrategy;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ConcurrencyStrategyConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    ConcurrencyConfig.class,
                    NoneSeatHoldStrategy.class,
                    PessimisticSeatHoldStrategy.class,
                    OptimisticSeatHoldStrategy.class)
            .withBean(ReservationCreationTxExecutor.class, () -> mock(ReservationCreationTxExecutor.class));

    @Test
    @DisplayName("tiggle.concurrency.strategy가 NONE이면 단일 NoneSeatHoldStrategy 빈만 등록되고 NO_LOCK 모드로 실행한다")
    void registersSingleNoneStrategyBeanWhenStrategyIsNone() {
        contextRunner.withPropertyValues("tiggle.concurrency.strategy=NONE").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ConcurrencyProperties.class).strategy()).isEqualTo(ConcurrencyStrategy.NONE);
            assertThat(context.getBeansOfType(ReservationSeatHoldStrategy.class))
                    .hasSize(1);
            ReservationSeatHoldStrategy strategy = context.getBean(ReservationSeatHoldStrategy.class);
            assertThat(strategy).isInstanceOf(NoneSeatHoldStrategy.class);

            CreateReservationCommand command = CreateReservationCommand.builder()
                    .memberId(1L)
                    .scheduleId(10L)
                    .seatIds(List.of(1001L))
                    .build();
            strategy.createReservation(command);

            verify(context.getBean(ReservationCreationTxExecutor.class)).execute(command, SeatHoldLockMode.NO_LOCK);
        });
    }

    @Test
    @DisplayName("tiggle.concurrency.strategy가 PESSIMISTIC이면 단일 PessimisticSeatHoldStrategy 빈이 기본 3초 타임아웃으로 등록된다")
    void registersSinglePessimisticStrategyBeanWithDefaultTimeout() {
        contextRunner
                .withPropertyValues("tiggle.concurrency.strategy=PESSIMISTIC")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ConcurrencyProperties properties = context.getBean(ConcurrencyProperties.class);
                    assertThat(properties.strategy()).isEqualTo(ConcurrencyStrategy.PESSIMISTIC);
                    assertThat(properties.pessimistic()).isNotNull();
                    assertThat(properties.pessimistic().lockTimeout()).isEqualTo(Duration.ofSeconds(3));
                    assertThat(context.getBeansOfType(ReservationSeatHoldStrategy.class))
                            .hasSize(1);
                    assertThat(context.getBean(ReservationSeatHoldStrategy.class))
                            .isInstanceOf(PessimisticSeatHoldStrategy.class);
                });
    }

    @Test
    @DisplayName("비관적 락의 대기 시간 설정이 1ms 미만이면 애플리케이션 컨텍스트의 기동이 차단된다")
    void failsContextStartupWhenPessimisticLockTimeoutIsLessThanOneMillisecond() {
        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=PESSIMISTIC", "tiggle.concurrency.pessimistic.lock-timeout=0ms")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasCauseInstanceOf(ConfigurationPropertiesBindException.class)
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });

        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=PESSIMISTIC", "tiggle.concurrency.pessimistic.lock-timeout=-1s")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasCauseInstanceOf(ConfigurationPropertiesBindException.class)
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    @DisplayName("tiggle.concurrency.strategy가 OPTIMISTIC이면 단일 OptimisticSeatHoldStrategy 빈이 기본 재시도 설정으로 등록된다")
    void registersSingleOptimisticStrategyBeanWithDefaultRetryProperties() {
        contextRunner
                .withPropertyValues("tiggle.concurrency.strategy=OPTIMISTIC")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ConcurrencyProperties properties = context.getBean(ConcurrencyProperties.class);
                    assertThat(properties.strategy()).isEqualTo(ConcurrencyStrategy.OPTIMISTIC);
                    assertThat(properties.optimistic()).isNotNull();
                    assertThat(properties.optimistic().maxRetries()).isEqualTo(3);
                    assertThat(properties.optimistic().initialBackoff()).isEqualTo(Duration.ofMillis(20));
                    assertThat(properties.optimistic().maxBackoff()).isEqualTo(Duration.ofSeconds(1));
                    assertThat(context.getBeansOfType(ReservationSeatHoldStrategy.class))
                            .hasSize(1);
                    assertThat(context.getBean(ReservationSeatHoldStrategy.class))
                            .isInstanceOf(OptimisticSeatHoldStrategy.class);
                });
    }

    @Test
    @DisplayName("낙관적 락의 최대 재시도 횟수는 0을 허용하며 부분 프로퍼티만 지정해도 나머지는 기본값이 유지된다")
    void allowsZeroMaxRetriesAndPreservesDefaultsOnPartialOverride() {
        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=OPTIMISTIC",
                        "tiggle.concurrency.optimistic.max-retries=0",
                        "tiggle.concurrency.optimistic.initial-backoff=5ms")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ConcurrencyProperties.Optimistic optimistic =
                            context.getBean(ConcurrencyProperties.class).optimistic();
                    assertThat(optimistic.maxRetries()).isZero();
                    assertThat(optimistic.initialBackoff()).isEqualTo(Duration.ofMillis(5));
                    assertThat(optimistic.maxBackoff()).isEqualTo(Duration.ofSeconds(1));
                });
    }

    @Test
    @DisplayName("낙관적 락의 설정 값이 허용 범위를 벗어나면 애플리케이션 컨텍스트의 기동이 차단된다")
    void failsContextStartupWhenOptimisticPropertiesAreOutOfRange() {
        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=OPTIMISTIC", "tiggle.concurrency.optimistic.max-retries=-1")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasCauseInstanceOf(ConfigurationPropertiesBindException.class)
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });

        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=OPTIMISTIC", "tiggle.concurrency.optimistic.initial-backoff=0ms")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasCauseInstanceOf(ConfigurationPropertiesBindException.class)
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });

        contextRunner
                .withPropertyValues(
                        "tiggle.concurrency.strategy=OPTIMISTIC",
                        "tiggle.concurrency.optimistic.initial-backoff=50ms",
                        "tiggle.concurrency.optimistic.max-backoff=20ms")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasCauseInstanceOf(ConfigurationPropertiesBindException.class)
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    @DisplayName("허용되지 않은 동시성 전략 값을 설정하면 애플리케이션 컨텍스트 기동 시 프로퍼티 바인딩 실패로 즉시 차단된다")
    void failsContextStartupWhenConcurrencyStrategyIsInvalid() {
        contextRunner.withPropertyValues("tiggle.concurrency.strategy=INVALID").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure())
                    .hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .isInstanceOf(ConfigurationPropertiesBindException.class);
        });
    }

    @Test
    @DisplayName("동시성 전략 값이 비어 있으면 프로퍼티 검증 실패로 애플리케이션 컨텍스트 기동이 차단된다")
    void failsContextStartupWhenConcurrencyStrategyIsMissing() {
        contextRunner.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).isInstanceOf(ConfigurationPropertiesBindException.class);
        });
    }
}
