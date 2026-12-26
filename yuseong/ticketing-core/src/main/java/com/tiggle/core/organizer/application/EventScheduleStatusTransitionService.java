package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 예매 오픈 및 마감 시각이 도래한 회차의 상태를 독립 트랜잭션 단위로 자동 전환하는 서비스입니다.
 * 단건 낙관적 락 충돌이나 예외가 같은 주기의 다른 회차 전환까지 롤백하지 않도록 클래스 수준 트랜잭션을 두지 않고
 * PROPAGATION_REQUIRES_NEW 전용 TransactionTemplate으로 회차마다 독립 커밋합니다.
 */
@Slf4j
@Service
public class EventScheduleStatusTransitionService {

    static final int DEFAULT_BATCH_SIZE = 100;
    static final Duration DEFAULT_MAX_EXECUTION_DURATION = Duration.ofSeconds(40);

    private static final List<ScheduleStatus> CLOSABLE_STATUSES =
            List.of(ScheduleStatus.SCHEDULED, ScheduleStatus.OPEN);

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final Duration maxExecutionDuration;

    public EventScheduleStatusTransitionService(
            EventRepository eventRepository,
            EventScheduleRepository eventScheduleRepository,
            PlatformTransactionManager transactionManager,
            Clock clock,
            @Value("${tiggle.scheduler.schedule-status.batch-size:100}") int batchSize,
            @Value("${tiggle.scheduler.schedule-status.max-execution-duration:PT40S}") Duration maxExecutionDuration) {
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository must not be null");
        this.eventScheduleRepository =
                Objects.requireNonNull(eventScheduleRepository, "eventScheduleRepository must not be null");
        Objects.requireNonNull(transactionManager, "transactionManager must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        Objects.requireNonNull(maxExecutionDuration, "maxExecutionDuration must not be null");
        if (maxExecutionDuration.isZero() || maxExecutionDuration.isNegative()) {
            throw new IllegalArgumentException("maxExecutionDuration must be positive");
        }
        this.batchSize = batchSize;
        this.maxExecutionDuration = maxExecutionDuration;
        // 상위 트랜잭션이 존재하더라도 회차마다 독립 커밋을 보장하기 위해 PROPAGATION_REQUIRES_NEW 전용 TransactionTemplate을 구성합니다.
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public ScheduleStatusTransitionResult transitionDueSchedules() {
        return transitionDueSchedules(clock.instant());
    }

    public ScheduleStatusTransitionResult transitionDueSchedules(Instant now) {
        Objects.requireNonNull(now, "now must not be null");

        Instant startedAt = clock.instant();
        // 오픈 대상이 폭주하더라도 마감 대상이 굶지 않도록 오픈 루프에는 전체 시간 예산의 절반만 할당합니다.
        TransitionBudget openBudget = TransitionBudget.builder()
                .startedAt(startedAt)
                .deadline(startedAt.plus(maxExecutionDuration.dividedBy(2)))
                .build();
        TransitionBudget totalBudget = TransitionBudget.builder()
                .startedAt(startedAt)
                .deadline(startedAt.plus(maxExecutionDuration))
                .build();
        Pageable batchPage = PageRequest.of(0, batchSize);

        PhaseTransitionCount openCounts = transitionPhaseInBatches(PhaseTransitionSpec.builder()
                .targetStatus(ScheduleStatus.OPEN)
                .budget(openBudget)
                .batchIdFetcher(lastId ->
                        eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, now, lastId, batchPage))
                .scheduleTransitionAction(scheduleId -> openSchedule(scheduleId, now))
                .build());
        PhaseTransitionCount closeCounts = transitionPhaseInBatches(PhaseTransitionSpec.builder()
                .targetStatus(ScheduleStatus.CLOSED)
                .budget(totalBudget)
                .batchIdFetcher(
                        lastId -> eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, now, lastId, batchPage))
                .scheduleTransitionAction(scheduleId -> closeSchedule(scheduleId, now))
                .build());

        int openedCount = openCounts.transitionedCount();
        int closedCount = closeCounts.transitionedCount();
        int failedCount = openCounts.failedCount() + closeCounts.failedCount();

        if (openedCount > 0 || closedCount > 0 || failedCount > 0) {
            log.info(
                    "회차 예매 상태 자동 전환을 완료했습니다. now={}, openedCount={}, closedCount={}, failedCount={}",
                    now,
                    openedCount,
                    closedCount,
                    failedCount);
        }

        return new ScheduleStatusTransitionResult(openedCount, closedCount, failedCount);
    }

    private PhaseTransitionCount transitionPhaseInBatches(PhaseTransitionSpec spec) {
        long lastId = 0L;
        int transitionedCount = 0;
        int failedCount = 0;

        while (true) {
            if (spec.budget().isExceeded(clock.instant())) {
                logBudgetExceeded(
                        spec.targetStatus(),
                        spec.budget(),
                        lastId,
                        new PhaseTransitionCount(transitionedCount, failedCount));
                break;
            }

            List<Long> candidateIds = spec.batchIdFetcher().apply(lastId);
            if (candidateIds.isEmpty()) {
                break;
            }

            boolean budgetExceededInBatch = false;
            for (Long scheduleId : candidateIds) {
                if (spec.budget().isExceeded(clock.instant())) {
                    logBudgetExceeded(
                            spec.targetStatus(),
                            spec.budget(),
                            lastId,
                            new PhaseTransitionCount(transitionedCount, failedCount));
                    budgetExceededInBatch = true;
                    break;
                }
                SingleTransitionOutcome outcome = executeInIndependentTransaction(
                        scheduleId,
                        spec.targetStatus(),
                        status -> spec.scheduleTransitionAction().test(scheduleId));
                if (outcome == SingleTransitionOutcome.TRANSITIONED) {
                    transitionedCount++;
                } else if (outcome == SingleTransitionOutcome.FAILED) {
                    failedCount++;
                }
                // 단건 실패로 상태가 바뀌지 않더라도 커서를 전진시켜 무한 루프와 뒤쪽 회차의 지연을 차단합니다.
                lastId = scheduleId;
            }

            if (budgetExceededInBatch || candidateIds.size() < batchSize) {
                break;
            }
        }

        return new PhaseTransitionCount(transitionedCount, failedCount);
    }

    private void logBudgetExceeded(
            ScheduleStatus targetStatus, TransitionBudget budget, long lastId, PhaseTransitionCount count) {
        long elapsedMs = budget.elapsedMs(clock.instant());
        log.warn(
                "회차 상태 자동 전환의 실행 시간 예산을 초과해 남은 대상을 다음 주기로 이월합니다. "
                        + "targetStatus={}, lastId={}, processedCount={}, failedCount={}, elapsedMs={}",
                targetStatus,
                lastId,
                count.transitionedCount(),
                count.failedCount(),
                elapsedMs);
    }

    private boolean openSchedule(Long scheduleId, Instant now) {
        EventSchedule schedule = eventScheduleRepository.findById(scheduleId).orElse(null);
        if (schedule == null
                || schedule.getStatus() != ScheduleStatus.SCHEDULED
                || schedule.getSalesOpenAt().isAfter(now)
                || !schedule.getSalesCloseAt().isAfter(now)) {
            return false;
        }
        // 행사의 기본 정보를 수정하는 작업(updateEvent)과의 TOCTOU 경합을 차단하기 위해 부모 Event의 @Version을 강제 증가시킵니다.
        Event event = eventRepository
                .findByIdWithOptimisticForceIncrement(schedule.getEventId())
                .orElse(null);
        if (event == null) {
            return false;
        }
        schedule.open();
        return true;
    }

    private boolean closeSchedule(Long scheduleId, Instant now) {
        EventSchedule schedule = eventScheduleRepository.findById(scheduleId).orElse(null);
        if (schedule == null
                || schedule.getStatus() == ScheduleStatus.CLOSED
                || schedule.getSalesCloseAt().isAfter(now)) {
            return false;
        }
        // SCHEDULED에서 CLOSED로 직행 마감할 때도 행사 수정(updateEvent)과의 TOCTOU 경합을 차단하기 위해 부모 Event의 @Version을 강제 증가시킵니다.
        if (schedule.getStatus() == ScheduleStatus.SCHEDULED) {
            Event event = eventRepository
                    .findByIdWithOptimisticForceIncrement(schedule.getEventId())
                    .orElse(null);
            if (event == null) {
                return false;
            }
        }
        schedule.close();
        return true;
    }

    private SingleTransitionOutcome executeInIndependentTransaction(
            Long scheduleId, ScheduleStatus targetStatus, TransactionCallback<Boolean> action) {
        try {
            // 커밋 시점의 낙관적 락 충돌까지 건별로 격리하기 위해 TransactionTemplate 바깥에서 예외를 처리합니다.
            Boolean transitioned = transactionTemplate.execute(action);
            return Boolean.TRUE.equals(transitioned)
                    ? SingleTransitionOutcome.TRANSITIONED
                    : SingleTransitionOutcome.SKIPPED;
        } catch (ObjectOptimisticLockingFailureException ex) {
            log.warn(
                    "회차 상태 자동 전환 중 낙관적 락 충돌이 발생해 다음 주기로 미룹니다. scheduleId={}, targetStatus={}",
                    scheduleId,
                    targetStatus,
                    ex);
            return SingleTransitionOutcome.FAILED;
        } catch (RuntimeException ex) {
            log.error(
                    "회차 상태 자동 전환 중 예외가 발생해 해당 회차를 건너뜁니다. scheduleId={}, targetStatus={}", scheduleId, targetStatus, ex);
            return SingleTransitionOutcome.FAILED;
        }
    }

    @Builder
    private record TransitionBudget(Instant startedAt, Instant deadline) {

        private boolean isExceeded(Instant now) {
            return !now.isBefore(deadline);
        }

        private long elapsedMs(Instant now) {
            return Duration.between(startedAt, now).toMillis();
        }
    }

    @Builder
    private record PhaseTransitionSpec(
            ScheduleStatus targetStatus,
            TransitionBudget budget,
            LongFunction<List<Long>> batchIdFetcher,
            LongPredicate scheduleTransitionAction) {}

    private record PhaseTransitionCount(int transitionedCount, int failedCount) {}

    private enum SingleTransitionOutcome {
        TRANSITIONED,
        SKIPPED,
        FAILED
    }
}
