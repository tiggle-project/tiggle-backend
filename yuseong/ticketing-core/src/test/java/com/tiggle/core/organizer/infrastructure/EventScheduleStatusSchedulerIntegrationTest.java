package com.tiggle.core.organizer.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.organizer.application.EventScheduleStatusTransitionService;
import com.tiggle.core.organizer.application.ScheduleStatusTransitionResult;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.EventUpdateSpec;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EventScheduleStatusSchedulerIntegrationTest {

    @Autowired
    private EventScheduleStatusTransitionService transitionService;

    @Autowired
    private EventScheduleStatusScheduler scheduler;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventImageRepository eventImageRepository;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private SeatGradeRepository seatGradeRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        cleanUp();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("PostgreSQL 환경에서 경계 시각(salesOpenAt == now, salesCloseAt == now)과 지연 직행을 포함해 대상 회차만 정확히 전환한다")
    void transitionsDueSchedulesWithExactBoundariesInPostgresql() {
        Member organizer = saveOrganizer("sched-int-1", "sched-int-1@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        Instant now = Instant.parse("2026-12-21T12:00:00Z");

        EventSchedule openExactBoundary =
                saveSchedule(event.getId(), now.minusSeconds(3600), now, now.plusSeconds(3600), now.plusSeconds(7200));
        EventSchedule openAfterStart = saveSchedule(
                event.getId(),
                now.minusSeconds(3600),
                now.minusSeconds(120),
                now.plusSeconds(1800),
                now.plusSeconds(7200));

        EventSchedule closeExactBoundary =
                saveSchedule(event.getId(), now.minusSeconds(7200), now.minusSeconds(3600), now, now.plusSeconds(3600));
        closeExactBoundary.open();
        eventScheduleRepository.save(closeExactBoundary);

        EventSchedule delayedScheduled = saveSchedule(
                event.getId(),
                now.minusSeconds(7200),
                now.minusSeconds(3600),
                now.minusSeconds(60),
                now.plusSeconds(3600));

        EventSchedule futureScheduled = saveSchedule(
                event.getId(), now.minusSeconds(60), now.plusSeconds(1), now.plusSeconds(3600), now.plusSeconds(7200));

        EventSchedule alreadyClosed = saveSchedule(
                event.getId(),
                now.minusSeconds(7200),
                now.minusSeconds(3600),
                now.minusSeconds(120),
                now.plusSeconds(3600));
        alreadyClosed.close();
        eventScheduleRepository.save(alreadyClosed);

        ScheduleStatusTransitionResult result = transitionService.transitionDueSchedules(now);

        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(2, 2, 0));
        assertThat(findStatus(openExactBoundary.getId())).isEqualTo(ScheduleStatus.OPEN);
        assertThat(findStatus(openAfterStart.getId())).isEqualTo(ScheduleStatus.OPEN);
        assertThat(findStatus(closeExactBoundary.getId())).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(findStatus(delayedScheduled.getId())).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(findStatus(futureScheduled.getId())).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(findStatus(alreadyClosed.getId())).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("Flyway V6 shedlock 테이블을 공유하는 두 스케줄러 인스턴스가 동시에 잠금을 시도하면 한 인스턴스만 작업을 실행한다")
    void allowsOnlyOneInstanceToExecuteWhenTwoInstancesCompeteForShedLock() throws Exception {
        LockProvider instance1Provider = createLockProvider("instance-1");
        LockProvider instance2Provider = createLockProvider("instance-2");
        LockingTaskExecutor instance1Executor = new DefaultLockingTaskExecutor(instance1Provider);
        LockingTaskExecutor instance2Executor = new DefaultLockingTaskExecutor(instance2Provider);

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger executionCount = new AtomicInteger();
        List<String> executedInstances = new CopyOnWriteArrayList<>();

        LockConfiguration lockConfig = new LockConfiguration(
                Instant.now(), EventScheduleStatusScheduler.LOCK_NAME, Duration.ofSeconds(50), Duration.ofSeconds(10));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> task1 = pool.submit(() -> runCompetingTask(
                    "instance-1",
                    instance1Executor,
                    lockConfig,
                    readyLatch,
                    startLatch,
                    executionCount,
                    executedInstances));
            Future<?> task2 = pool.submit(() -> runCompetingTask(
                    "instance-2",
                    instance2Executor,
                    lockConfig,
                    readyLatch,
                    startLatch,
                    executionCount,
                    executedInstances));

            assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            task1.get(10, TimeUnit.SECONDS);
            task2.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(executionCount.get()).isEqualTo(1);
        assertThat(executedInstances).hasSize(1);

        String lockedBy = jdbcTemplate.queryForObject(
                "SELECT locked_by FROM shedlock WHERE name = ?", String.class, EventScheduleStatusScheduler.LOCK_NAME);
        assertThat(lockedBy).isEqualTo(executedInstances.getFirst());
    }

    @Test
    @DisplayName("스프링 스케줄러 빈의 @SchedulerLock AOP 프록시가 최소 잠금 시간 내 중복 호출을 건너뛴다")
    void skipsDuplicateInvocationWithinLockAtLeastForViaSchedulerLockProxy() {
        Member organizer = saveOrganizer("sched-int-2", "sched-int-2@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        EventSchedule firstDueSchedule = saveSchedule(
                event.getId(),
                base.minusSeconds(3600),
                base.minusSeconds(60),
                base.plusSeconds(3600),
                base.plusSeconds(7200));

        scheduler.transitionDueSchedules();

        assertThat(findStatus(firstDueSchedule.getId())).isEqualTo(ScheduleStatus.OPEN);
        Integer lockRowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM shedlock WHERE name = ?", Integer.class, EventScheduleStatusScheduler.LOCK_NAME);
        assertThat(lockRowCount).isEqualTo(1);

        EventSchedule secondDueSchedule = saveSchedule(
                event.getId(),
                base.minusSeconds(3600),
                base.minusSeconds(30),
                base.plusSeconds(3600),
                base.plusSeconds(7200));

        scheduler.transitionDueSchedules();

        assertThat(findStatus(secondDueSchedule.getId())).isEqualTo(ScheduleStatus.SCHEDULED);
    }

    @Test
    @DisplayName("오픈 대상 SCHEDULED 회차가 배치 크기(100건)를 초과하는 101건이어도 1회 실행으로 커서 루프를 통해 모두 OPEN으로 전환한다")
    void transitionsAllOpenSchedulesAcrossBatchesInSingleRun() {
        Member organizer = saveOrganizer("sched-batch-1", "sched-batch-1@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        Instant now = Instant.parse("2026-12-21T12:00:00Z");

        for (int i = 0; i < 101; i++) {
            saveSchedule(
                    event.getId(),
                    now.minusSeconds(3600),
                    now.minusSeconds(101 - i),
                    now.plusSeconds(3600),
                    now.plusSeconds(7200));
        }

        ScheduleStatusTransitionResult result = transitionService.transitionDueSchedules(now);
        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(101, 0, 0));

        long openedCount = eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(event.getId()).stream()
                .filter(schedule -> schedule.getStatus() == ScheduleStatus.OPEN)
                .count();
        assertThat(openedCount).isEqualTo(101L);
    }

    @Test
    @DisplayName("마감 대상 OPEN 회차가 배치 크기(100건)를 초과하는 101건이어도 1회 실행으로 커서 루프를 통해 모두 CLOSED로 전환한다")
    void transitionsAllCloseSchedulesAcrossBatchesInSingleRun() {
        Member organizer = saveOrganizer("sched-batch-close-1", "sched-batch-close-1@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        Instant now = Instant.parse("2026-12-21T12:00:00Z");

        for (int i = 0; i < 101; i++) {
            EventSchedule schedule = saveSchedule(
                    event.getId(),
                    now.minusSeconds(7200),
                    now.minusSeconds(3600),
                    now.minusSeconds(101 - i),
                    now.plusSeconds(3600));
            schedule.open();
            eventScheduleRepository.save(schedule);
        }

        ScheduleStatusTransitionResult result = transitionService.transitionDueSchedules(now);
        assertThat(result).isEqualTo(new ScheduleStatusTransitionResult(0, 101, 0));

        long closedCount = eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(event.getId()).stream()
                .filter(schedule -> schedule.getStatus() == ScheduleStatus.CLOSED)
                .count();
        assertThat(closedCount).isEqualTo(101L);
    }

    private void runCompetingTask(
            String instanceName,
            LockingTaskExecutor executor,
            LockConfiguration lockConfig,
            CountDownLatch readyLatch,
            CountDownLatch startLatch,
            AtomicInteger executionCount,
            List<String> executedInstances) {
        readyLatch.countDown();
        try {
            if (!startLatch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("startLatch timed out");
            }
            executor.executeWithLock(
                    (Runnable) () -> {
                        executionCount.incrementAndGet();
                        executedInstances.add(instanceName);
                    },
                    lockConfig);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private LockProvider createLockProvider(String lockedBy) {
        return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                .withLockedByValue(lockedBy)
                .usingDbTime()
                .build());
    }

    @Test
    @DisplayName("SCHEDULED에서 CLOSED로 직행하는 마감과 행사 수정이 겹치면 낙관적 락 충돌로 동시에 성공하지 못한다")
    void detectsConflictBetweenDelayedDirectCloseAndEventUpdate() throws Exception {
        Member organizer = saveOrganizer("sched-toctou-1", "sched-toctou-1@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        Instant now = Instant.parse("2026-12-21T12:00:00Z");
        EventSchedule delayedSchedule = saveSchedule(
                event.getId(),
                now.minusSeconds(7200),
                now.minusSeconds(3600),
                now.minusSeconds(60),
                now.plusSeconds(3600));

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
                        Event lockedEvent = eventRepository
                                .findByIdWithOptimisticForceIncrement(event.getId())
                                .orElseThrow();
                        boolean hasOpenedOrClosed = eventScheduleRepository.existsByEventIdAndStatusIn(
                                event.getId(), List.of(ScheduleStatus.OPEN, ScheduleStatus.CLOSED));
                        assertThat(hasOpenedOrClosed).isFalse();

                        // 행사 수정 트랜잭션이 아직 커밋되기 전에 별도 스레드에서 SCHEDULED -> CLOSED 직행 마감을 먼저 커밋합니다.
                        Future<ScheduleStatusTransitionResult> closeFuture =
                                executor.submit(() -> transitionService.transitionDueSchedules(now));
                        try {
                            ScheduleStatusTransitionResult result = closeFuture.get(10, TimeUnit.SECONDS);
                            assertThat(result.closedCount()).isEqualTo(1);
                        } catch (Exception ex) {
                            throw new RuntimeException(ex);
                        }

                        lockedEvent.update(
                                organizer.getId(),
                                EventUpdateSpec.builder()
                                        .title("동시 수정된 제목")
                                        .description(lockedEvent.getDescription())
                                        .venue(lockedEvent.getVenue())
                                        .category(lockedEvent.getCategory())
                                        .build(),
                                false);
                    }))
                    .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        } finally {
            executor.shutdownNow();
        }

        assertThat(findStatus(delayedSchedule.getId())).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("cleanUp은 event_images 행이 남아 있어도 외래 키 제약 위반 없이 모든 테이블을 정리한다")
    void cleanUpDeletesEventImagesBeforeEvents() {
        Member organizer = saveOrganizer("sched-cleanup-1", "sched-cleanup-1@tiggle.dev");
        Event event = saveEvent(organizer.getId());
        String objectKey = EventImage.generateObjectKey(event.getId(), "image/png");
        eventImageRepository.save(EventImage.builder()
                .eventId(event.getId())
                .objectKey(objectKey)
                .contentType("image/png")
                .fileSize(1024L)
                .currentImageCount(0L)
                .build());

        try {
            assertThatCode(this::cleanUp).doesNotThrowAnyException();
        } finally {
            eventImageRepository.deleteAllInBatch();
        }
    }

    private void cleanUp() {
        jdbcTemplate.update("DELETE FROM shedlock");
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventImageRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        memberRepository.deleteAll();
    }

    private Member saveOrganizer(String providerId, String email) {
        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name("주최자")
                .build();
        member.grantOrganizer();
        return memberRepository.save(member);
    }

    private Event saveEvent(Long organizerId) {
        return eventRepository.save(Event.builder()
                .organizerId(organizerId)
                .title("티글 콘서트")
                .description("자동 전환 통합 테스트 행사입니다.")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build());
    }

    private EventSchedule saveSchedule(
            Long eventId, Instant createdAt, Instant salesOpenAt, Instant salesCloseAt, Instant performanceAt) {
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(createdAt)
                .build());
    }

    private ScheduleStatus findStatus(Long scheduleId) {
        return eventScheduleRepository.findById(scheduleId).orElseThrow().getStatus();
    }
}
