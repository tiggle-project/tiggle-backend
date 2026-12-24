package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class EventScheduleStatusTransitionServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final Long EVENT_ID = 100L;
    private static final Pageable DEFAULT_BATCH_PAGE =
            PageRequest.of(0, EventScheduleStatusTransitionService.DEFAULT_BATCH_SIZE);
    private static final List<ScheduleStatus> CLOSABLE_STATUSES =
            List.of(ScheduleStatus.SCHEDULED, ScheduleStatus.OPEN);

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    private EventScheduleStatusTransitionService service;

    @BeforeEach
    void setUp() {
        service = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                createNoOpTransactionManager(),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                EventScheduleStatusTransitionService.DEFAULT_BATCH_SIZE,
                EventScheduleStatusTransitionService.DEFAULT_MAX_EXECUTION_DURATION);
    }

    @Test
    @DisplayName("현재 시각이 예매 오픈 시각 이상이고 마감 시각 미만인 SCHEDULED 회차(salesOpenAt == now 포함)는 부모 Event 낙관적 락을 걸고 OPEN으로 전환된다")
    void opensScheduledSchedulesAtOrAfterSalesOpenAt() {
        Event event = createEvent(EVENT_ID);
        EventSchedule exactBoundary = createSchedule(
                1L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule pastOpen = createSchedule(
                2L,
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(30),
                FIXED_NOW.plusSeconds(3600),
                FIXED_NOW.plusSeconds(7200));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of(1L, 2L));
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of());
        given(eventScheduleRepository.findById(1L)).willReturn(Optional.of(exactBoundary));
        given(eventScheduleRepository.findById(2L)).willReturn(Optional.of(pastOpen));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(2, 0, 0));
        assertThat(exactBoundary.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(pastOpen.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        verify(eventRepository, times(2)).findByIdWithOptimisticForceIncrement(EVENT_ID);
    }

    @Test
    @DisplayName("현재 시각이 예매 마감 시각 이상인 OPEN 회차(salesCloseAt == now 포함)는 CLOSED로 전환된다")
    void closesOpenSchedulesAtOrAfterSalesCloseAt() {
        EventSchedule exactBoundary = createSchedule(
                10L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        exactBoundary.open();
        EventSchedule pastClose = createSchedule(
                11L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(60),
                FIXED_NOW.plusSeconds(3600));
        pastClose.open();

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of(10L, 11L));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(exactBoundary));
        given(eventScheduleRepository.findById(11L)).willReturn(Optional.of(pastClose));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 2, 0));
        assertThat(exactBoundary.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(pastClose.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verifyNoInteractions(eventRepository);
    }

    @Test
    @DisplayName("오픈 시각과 마감 시각이 모두 지난 SCHEDULED 회차는 부모 Event 낙관적 락을 걸고 OPEN을 거치지 않고 곧바로 CLOSED로 전환된다")
    void closesDelayedScheduledDirectlyWithoutOpening() {
        Event event = createEvent(EVENT_ID);
        EventSchedule delayedScheduled = createSchedule(
                20L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(10),
                FIXED_NOW.plusSeconds(3600));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of(20L));
        given(eventScheduleRepository.findById(20L)).willReturn(Optional.of(delayedScheduled));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 1, 0));
        assertThat(delayedScheduled.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventRepository).findByIdWithOptimisticForceIncrement(EVENT_ID);
    }

    @Test
    @DisplayName("전환 대상이 없거나 이미 조건이 바뀐 회차는 상태를 변경하지 않는다")
    void skipsWhenNoDueSchedulesOrAlreadyTransitioned() {
        EventSchedule futureSchedule = createSchedule(
                30L,
                FIXED_NOW.minusSeconds(60),
                FIXED_NOW.plusSeconds(60),
                FIXED_NOW.plusSeconds(3600),
                FIXED_NOW.plusSeconds(7200));
        EventSchedule alreadyClosed = createSchedule(
                31L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(60),
                FIXED_NOW.plusSeconds(3600));
        alreadyClosed.close();

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of(30L));
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of(31L));
        given(eventScheduleRepository.findById(30L)).willReturn(Optional.of(futureSchedule));
        given(eventScheduleRepository.findById(31L)).willReturn(Optional.of(alreadyClosed));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 0, 0));
        assertThat(futureSchedule.getStatus()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(alreadyClosed.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventScheduleRepository)
                .findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE));
        verifyNoInteractions(eventRepository);
        verifyNoMoreInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("한 회차에서 부모 Event 낙관적 락 충돌이 발생해도 해당 회차만 실패로 집계하고 나머지 회차 전환은 계속 진행한다")
    void isolatesOptimisticLockConflictPerSchedule() {
        Event event = createEvent(EVENT_ID);
        EventSchedule conflictingSchedule = createSchedule(
                40L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule healthyOpenSchedule = createSchedule(
                41L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule healthyCloseSchedule = createSchedule(
                42L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        healthyCloseSchedule.open();

        AtomicInteger commitAttempts = new AtomicInteger();
        PlatformTransactionManager conflictOnFirstCommit = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                if (commitAttempts.incrementAndGet() == 1) {
                    throw new ObjectOptimisticLockingFailureException(Event.class, EVENT_ID);
                }
            }

            @Override
            public void rollback(TransactionStatus status) {}
        };
        EventScheduleStatusTransitionService conflictService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                conflictOnFirstCommit,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                EventScheduleStatusTransitionService.DEFAULT_BATCH_SIZE,
                EventScheduleStatusTransitionService.DEFAULT_MAX_EXECUTION_DURATION);

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of(40L, 41L));
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of(42L));
        given(eventScheduleRepository.findById(40L)).willReturn(Optional.of(conflictingSchedule));
        given(eventScheduleRepository.findById(41L)).willReturn(Optional.of(healthyOpenSchedule));
        given(eventScheduleRepository.findById(42L)).willReturn(Optional.of(healthyCloseSchedule));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = conflictService.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(1, 1, 1));
        assertThat(healthyOpenSchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(healthyCloseSchedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventRepository, times(2)).findByIdWithOptimisticForceIncrement(EVENT_ID);
    }

    @Test
    @DisplayName("배치 조회 시 PageRequest.of(0, batchSize)를 전달하고 내부 TransactionTemplate은 PROPAGATION_REQUIRES_NEW로 설정된다")
    void usesConfiguredBatchSizeAndRequiresNewPropagation() {
        TransactionTemplate internalTemplate =
                (TransactionTemplate) ReflectionTestUtils.getField(service, "transactionTemplate");
        assertThat(internalTemplate).isNotNull();
        assertThat(internalTemplate.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of());

        service.transitionDueSchedules();

        verify(eventScheduleRepository).findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE);
        verify(eventScheduleRepository).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE);
    }

    @Test
    @DisplayName("오픈 또는 마감 대상 회차가 배치 크기를 초과하면 단일 id 커서를 전진시키며 한 주기 안에 모두 전환한다")
    void loopsAcrossBatchesWithCursorWhenDueSchedulesExceedBatchSize() {
        Pageable smallPage = PageRequest.of(0, 2);
        EventScheduleStatusTransitionService smallBatchService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                createNoOpTransactionManager(),
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                2,
                Duration.ofSeconds(40));

        Event event = createEvent(EVENT_ID);
        EventSchedule open1 = createSchedule(
                1L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule open2 = createSchedule(
                2L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule open3 = createSchedule(
                3L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));

        EventSchedule close1 = createSchedule(
                10L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        close1.open();
        EventSchedule close2 = createSchedule(
                11L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        close2.open();
        EventSchedule close3 = createSchedule(
                12L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        close3.open();

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(1L, 2L));
        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 2L, smallPage))
                .willReturn(List.of(3L));
        given(eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(10L, 11L));
        given(eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 11L, smallPage))
                .willReturn(List.of(12L));

        given(eventScheduleRepository.findById(1L)).willReturn(Optional.of(open1));
        given(eventScheduleRepository.findById(2L)).willReturn(Optional.of(open2));
        given(eventScheduleRepository.findById(3L)).willReturn(Optional.of(open3));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(close1));
        given(eventScheduleRepository.findById(11L)).willReturn(Optional.of(close2));
        given(eventScheduleRepository.findById(12L)).willReturn(Optional.of(close3));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = smallBatchService.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(3, 3, 0));
        assertThat(open1.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(open2.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(open3.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(close1.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(close2.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(close3.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventScheduleRepository).findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage);
        verify(eventScheduleRepository).findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 2L, smallPage);
        verify(eventScheduleRepository).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage);
        verify(eventScheduleRepository).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 11L, smallPage);
    }

    @Test
    @DisplayName("배치 안에서 특정 회차가 실패해도 커서가 정상 전진해 무한 루프 없이 다음 배치의 회차를 이어서 전환한다")
    void advancesCursorPastFailedScheduleWithoutInfiniteLoop() {
        Pageable smallPage = PageRequest.of(0, 2);
        AtomicInteger commitAttempts = new AtomicInteger();
        PlatformTransactionManager conflictOnFirstCommit = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                if (commitAttempts.incrementAndGet() == 1) {
                    throw new ObjectOptimisticLockingFailureException(Event.class, EVENT_ID);
                }
            }

            @Override
            public void rollback(TransactionStatus status) {}
        };
        EventScheduleStatusTransitionService smallBatchService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                conflictOnFirstCommit,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                2,
                Duration.ofSeconds(40));

        Event event = createEvent(EVENT_ID);
        EventSchedule failingSchedule = createSchedule(
                40L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule secondSchedule = createSchedule(
                41L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule nextBatchSchedule = createSchedule(
                42L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(40L, 41L));
        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 41L, smallPage))
                .willReturn(List.of(42L));
        given(eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of());
        given(eventScheduleRepository.findById(40L)).willReturn(Optional.of(failingSchedule));
        given(eventScheduleRepository.findById(41L)).willReturn(Optional.of(secondSchedule));
        given(eventScheduleRepository.findById(42L)).willReturn(Optional.of(nextBatchSchedule));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = smallBatchService.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(2, 0, 1));
        assertThat(secondSchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(nextBatchSchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        verify(eventScheduleRepository).findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 41L, smallPage);
    }

    @Test
    @DisplayName("오픈 루프가 전체 시간 예산의 절반을 초과하면 오픈 루프를 중단하고 남은 시간 예산으로 마감 루프를 정상 실행한다")
    void stopsOpenLoopAtHalfTimeBudgetAndContinuesCloseLoop() {
        Pageable smallPage = PageRequest.of(0, 2);
        MutableClock mutableClock = new MutableClock(FIXED_NOW);
        PlatformTransactionManager advancingClockTxManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                // 첫 번째 오픈 회차 처리 후 20초가 경과해 오픈 절반 예산에 도달한 상황을 재현합니다.
                mutableClock.advance(Duration.ofSeconds(20));
            }

            @Override
            public void rollback(TransactionStatus status) {}
        };
        EventScheduleStatusTransitionService budgetedService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                advancingClockTxManager,
                mutableClock,
                2,
                Duration.ofSeconds(40));

        Event event = createEvent(EVENT_ID);
        EventSchedule open1 = createSchedule(
                1L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule close1 = createSchedule(
                10L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        close1.open();

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(1L, 2L));
        given(eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(10L));
        given(eventScheduleRepository.findById(1L)).willReturn(Optional.of(open1));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(close1));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = budgetedService.transitionDueSchedules(FIXED_NOW);

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(1, 1, 0));
        assertThat(open1.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(close1.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventScheduleRepository, never()).findById(2L);
        verify(eventScheduleRepository, never()).findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 2L, smallPage);
        verify(eventScheduleRepository).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage);
    }

    @Test
    @DisplayName("전체 시간 예산을 초과하면 마감 루프를 안전하게 중단하고 남은 대상은 다음 주기로 넘긴다")
    void stopsCloseLoopWhenTotalTimeBudgetExceeded() {
        Pageable smallPage = PageRequest.of(0, 2);
        MutableClock mutableClock = new MutableClock(FIXED_NOW);
        PlatformTransactionManager advancingClockTxManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                // 첫 번째 마감 회차 처리 후 전체 시간 예산(40초)에 도달한 상황을 재현합니다.
                mutableClock.advance(Duration.ofSeconds(40));
            }

            @Override
            public void rollback(TransactionStatus status) {}
        };
        EventScheduleStatusTransitionService budgetedService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                advancingClockTxManager,
                mutableClock,
                2,
                Duration.ofSeconds(40));

        EventSchedule close1 = createSchedule(
                10L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW,
                FIXED_NOW.plusSeconds(3600));
        close1.open();

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(10L, 11L));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(close1));

        ScheduleStatusTransitionResult result = budgetedService.transitionDueSchedules(FIXED_NOW);

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 1, 0));
        assertThat(close1.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventScheduleRepository, never()).findById(11L);
        verify(eventScheduleRepository, never()).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 11L, smallPage);
    }

    @Test
    @DisplayName("maxExecutionDuration이 0 이하이면 생성 시 IllegalArgumentException으로 거절한다")
    void rejectsNonPositiveMaxExecutionDuration() {
        assertThatThrownBy(() -> new EventScheduleStatusTransitionService(
                        eventRepository,
                        eventScheduleRepository,
                        createNoOpTransactionManager(),
                        Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                        100,
                        Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new EventScheduleStatusTransitionService(
                        eventRepository,
                        eventScheduleRepository,
                        createNoOpTransactionManager(),
                        Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                        100,
                        Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("batchSize가 0 이하이면 생성 시 IllegalArgumentException으로 거절한다")
    void rejectsNonPositiveBatchSize() {
        assertThatThrownBy(() -> new EventScheduleStatusTransitionService(
                        eventRepository,
                        eventScheduleRepository,
                        createNoOpTransactionManager(),
                        Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                        0,
                        Duration.ofSeconds(40)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new EventScheduleStatusTransitionService(
                        eventRepository,
                        eventScheduleRepository,
                        createNoOpTransactionManager(),
                        Clock.fixed(FIXED_NOW, ZoneOffset.UTC),
                        -5,
                        Duration.ofSeconds(40)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("한 회차 처리 중 일반 RuntimeException이 발생해도 해당 회차만 실패 집계하고 다음 회차 전환을 계속 진행한다")
    void isolatesUnexpectedRuntimeExceptionPerSchedule() {
        Event event = createEvent(EVENT_ID);
        EventSchedule healthySchedule = createSchedule(
                51L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, DEFAULT_BATCH_PAGE))
                .willReturn(List.of(50L, 51L));
        given(eventScheduleRepository.findIdsToClose(
                        eq(CLOSABLE_STATUSES), eq(FIXED_NOW), eq(0L), eq(DEFAULT_BATCH_PAGE)))
                .willReturn(List.of());
        given(eventScheduleRepository.findById(50L)).willThrow(new IllegalStateException("예상치 못한 DB 오류"));
        given(eventScheduleRepository.findById(51L)).willReturn(Optional.of(healthySchedule));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(1, 0, 1));
        assertThat(healthySchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
    }

    @Test
    @DisplayName("오픈 루프 도중 전체 시간 예산이 모두 소진되면 마감 루프를 실행하지 않고 안전하게 종료한다")
    void skipsCloseLoopWhenTotalTimeBudgetExhaustedDuringOpenLoop() {
        Pageable smallPage = PageRequest.of(0, 2);
        MutableClock mutableClock = new MutableClock(FIXED_NOW);
        PlatformTransactionManager advancingClockTxManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                // 첫 번째 오픈 회차 처리 중 전체 시간 예산(40초)이 모두 소진된 상황을 재현합니다.
                mutableClock.advance(Duration.ofSeconds(40));
            }

            @Override
            public void rollback(TransactionStatus status) {}
        };
        EventScheduleStatusTransitionService budgetedService = new EventScheduleStatusTransitionService(
                eventRepository,
                eventScheduleRepository,
                advancingClockTxManager,
                mutableClock,
                2,
                Duration.ofSeconds(40));

        Event event = createEvent(EVENT_ID);
        EventSchedule open1 = createSchedule(
                1L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW, 0L, smallPage))
                .willReturn(List.of(1L, 2L));
        given(eventScheduleRepository.findById(1L)).willReturn(Optional.of(open1));
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));

        ScheduleStatusTransitionResult result = budgetedService.transitionDueSchedules(FIXED_NOW);

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(1, 0, 0));
        assertThat(open1.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        verify(eventScheduleRepository, never()).findById(2L);
        verify(eventScheduleRepository, never()).findIdsToClose(CLOSABLE_STATUSES, FIXED_NOW, 0L, smallPage);
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        private void advance(Duration duration) {
            current.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    private PlatformTransactionManager createNoOpTransactionManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {}

            @Override
            public void rollback(TransactionStatus status) {}
        };
    }

    private Event createEvent(Long id) {
        Event event = Event.builder()
                .organizerId(10L)
                .title("티글 콘서트")
                .description("자동 전환 테스트 행사입니다.")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build();
        ReflectionTestUtils.setField(event, "id", id);
        return event;
    }

    private EventSchedule createSchedule(
            Long id, Instant createdAt, Instant salesOpenAt, Instant salesCloseAt, Instant performanceAt) {
        EventSchedule schedule = EventSchedule.builder()
                .eventId(EVENT_ID)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(createdAt)
                .build();
        ReflectionTestUtils.setField(schedule, "id", id);
        return schedule;
    }
}
