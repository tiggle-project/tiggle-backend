package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class EventScheduleStatusTransitionServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final List<ScheduleStatus> CLOSABLE_STATUSES =
            List.of(ScheduleStatus.SCHEDULED, ScheduleStatus.OPEN);

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    private EventScheduleStatusTransitionService service;

    @BeforeEach
    void setUp() {
        TransactionTemplate immediateTransactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                TransactionStatus status = new SimpleTransactionStatus();
                return action.doInTransaction(status);
            }
        };
        service = new EventScheduleStatusTransitionService(
                eventScheduleRepository, immediateTransactionTemplate, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("현재 시각이 예매 오픈 시각 이상이고 마감 시각 미만인 SCHEDULED 회차(salesOpenAt == now 포함)는 OPEN으로 전환된다")
    void opensScheduledSchedulesAtOrAfterSalesOpenAt() {
        EventSchedule exactBoundary = createSchedule(
                1L, FIXED_NOW.minusSeconds(3600), FIXED_NOW, FIXED_NOW.plusSeconds(3600), FIXED_NOW.plusSeconds(7200));
        EventSchedule pastOpen = createSchedule(
                2L,
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(30),
                FIXED_NOW.plusSeconds(3600),
                FIXED_NOW.plusSeconds(7200));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW))
                .willReturn(List.of(1L, 2L));
        given(eventScheduleRepository.findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW)))
                .willReturn(List.of());
        given(eventScheduleRepository.findById(1L)).willReturn(Optional.of(exactBoundary));
        given(eventScheduleRepository.findById(2L)).willReturn(Optional.of(pastOpen));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(2, 0, 0));
        assertThat(exactBoundary.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(pastOpen.getStatus()).isEqualTo(ScheduleStatus.OPEN);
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

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW)))
                .willReturn(List.of(10L, 11L));
        given(eventScheduleRepository.findById(10L)).willReturn(Optional.of(exactBoundary));
        given(eventScheduleRepository.findById(11L)).willReturn(Optional.of(pastClose));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 2, 0));
        assertThat(exactBoundary.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(pastClose.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("오픈 시각과 마감 시각이 모두 지난 SCHEDULED 회차는 OPEN을 거치지 않고 곧바로 CLOSED로 전환된다")
    void closesDelayedScheduledDirectlyWithoutOpening() {
        EventSchedule delayedScheduled = createSchedule(
                20L,
                FIXED_NOW.minusSeconds(7200),
                FIXED_NOW.minusSeconds(3600),
                FIXED_NOW.minusSeconds(10),
                FIXED_NOW.plusSeconds(3600));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW))
                .willReturn(List.of());
        given(eventScheduleRepository.findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW)))
                .willReturn(List.of(20L));
        given(eventScheduleRepository.findById(20L)).willReturn(Optional.of(delayedScheduled));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 1, 0));
        assertThat(delayedScheduled.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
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

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW))
                .willReturn(List.of(30L));
        given(eventScheduleRepository.findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW)))
                .willReturn(List.of(31L));
        given(eventScheduleRepository.findById(30L)).willReturn(Optional.of(futureSchedule));
        given(eventScheduleRepository.findById(31L)).willReturn(Optional.of(alreadyClosed));

        ScheduleStatusTransitionResult result = service.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 0, 0));
        assertThat(futureSchedule.getStatus()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(alreadyClosed.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
        verify(eventScheduleRepository).findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW));
        verifyNoMoreInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("한 회차에서 낙관적 락 충돌이 발생해도 해당 회차만 실패로 집계하고 나머지 회차 전환은 계속 진행한다")
    void isolatesOptimisticLockConflictPerSchedule() {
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

        AtomicInteger txAttempts = new AtomicInteger();
        TransactionTemplate conflictOnFirstTransactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                int attempt = txAttempts.incrementAndGet();
                T result = action.doInTransaction(new SimpleTransactionStatus());
                if (attempt == 1) {
                    throw new ObjectOptimisticLockingFailureException(EventSchedule.class, 40L);
                }
                return result;
            }
        };
        EventScheduleStatusTransitionService conflictService = new EventScheduleStatusTransitionService(
                eventScheduleRepository, conflictOnFirstTransactionTemplate, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        given(eventScheduleRepository.findIdsToOpen(ScheduleStatus.SCHEDULED, FIXED_NOW))
                .willReturn(List.of(40L, 41L));
        given(eventScheduleRepository.findIdsToClose(eq(CLOSABLE_STATUSES), eq(FIXED_NOW)))
                .willReturn(List.of(42L));
        given(eventScheduleRepository.findById(40L)).willReturn(Optional.of(conflictingSchedule));
        given(eventScheduleRepository.findById(41L)).willReturn(Optional.of(healthyOpenSchedule));
        given(eventScheduleRepository.findById(42L)).willReturn(Optional.of(healthyCloseSchedule));

        ScheduleStatusTransitionResult result = conflictService.transitionDueSchedules();

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(1, 1, 1));
        assertThat(healthyOpenSchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(healthyCloseSchedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    private EventSchedule createSchedule(
            Long id, Instant createdAt, Instant salesOpenAt, Instant salesCloseAt, Instant performanceAt) {
        EventSchedule schedule = EventSchedule.builder()
                .eventId(100L)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(createdAt)
                .build();
        ReflectionTestUtils.setField(schedule, "id", id);
        return schedule;
    }
}
