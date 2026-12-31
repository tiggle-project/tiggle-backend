package com.tiggle.core.reservation.support;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCommandService;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.domain.ReservationRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M2 동시성 시나리오 1(단일 좌석 경합과 다중 좌석 교차 경합)의 데이터 준비, 동시 실행,
 * 직접 정리 및 불변식 검증을 공유하는 테스트 지원 클래스입니다.
 */
public class ReservationConcurrencyTestSupport {

    public static final int DEFAULT_SINGLE_SEAT_REQUEST_COUNT = 50;
    public static final int DEFAULT_REPEAT_COUNT = 3;
    private static final int DEFAULT_SEAT_PRICE = 150_000;
    private static final long RACE_TIMEOUT_SECONDS = 30L;

    private final ReservationCommandService reservationCommandService;
    private final MemberRepository memberRepository;
    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final SeatGradeRepository seatGradeRepository;
    private final SeatRepository seatRepository;
    private final ReservationRepository reservationRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ReservationInvariantChecker invariantChecker;

    public ReservationConcurrencyTestSupport(
            ReservationCommandService reservationCommandService,
            MemberRepository memberRepository,
            EventRepository eventRepository,
            EventScheduleRepository eventScheduleRepository,
            SeatGradeRepository seatGradeRepository,
            SeatRepository seatRepository,
            ReservationRepository reservationRepository,
            JdbcTemplate jdbcTemplate) {
        this.reservationCommandService = Objects.requireNonNull(reservationCommandService);
        this.memberRepository = Objects.requireNonNull(memberRepository);
        this.eventRepository = Objects.requireNonNull(eventRepository);
        this.eventScheduleRepository = Objects.requireNonNull(eventScheduleRepository);
        this.seatGradeRepository = Objects.requireNonNull(seatGradeRepository);
        this.seatRepository = Objects.requireNonNull(seatRepository);
        this.reservationRepository = Objects.requireNonNull(reservationRepository);
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.invariantChecker = new ReservationInvariantChecker(jdbcTemplate);
    }

    /** 테스트 메서드에 @Transactional을 붙이지 않고도 독립된 초기 상태를 보장하기 위해 관련 테이블을 직접 비웁니다. */
    public void cleanup() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        reservationRepository.deleteAllInBatch();
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    /** 동시성 실험에 필요한 주최자, 구매자 목록, 열린 회차, 좌석 목록을 생성해 반환합니다. */
    public ScenarioFixture prepareScenario(String prefix, int buyerCount, int seatCount) {
        if (buyerCount <= 0) {
            throw new IllegalArgumentException("buyerCount must be positive");
        }
        if (seatCount <= 0) {
            throw new IllegalArgumentException("seatCount must be positive");
        }

        Member organizer = saveOrganizer(prefix + "-org", prefix + "-org@tiggle.dev", "주최자");
        List<Long> buyerIds = new ArrayList<>(buyerCount);
        for (int i = 0; i < buyerCount; i++) {
            Member buyer = saveBuyer(prefix + "-buyer-" + i, prefix + "-buyer-" + i + "@tiggle.dev", "구매자" + i);
            buyerIds.add(buyer.getId());
        }

        Event event = eventRepository.save(Event.builder()
                .organizerId(organizer.getId())
                .title(prefix + " 동시성 콘서트")
                .description("시나리오 1 동시성 검증 행사입니다.")
                .venue("올림픽공원 KSPO DOME")
                .category(EventCategory.CONCERT)
                .build());

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant pastBase = now.minusSeconds(120);
        EventSchedule schedule = EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(now.plusSeconds(86400 * 5))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(now.plusSeconds(86400 * 4))
                .now(pastBase)
                .build();
        schedule.open();
        EventSchedule savedSchedule = eventScheduleRepository.save(schedule);

        SeatGrade grade = seatGradeRepository.save(SeatGrade.builder()
                .scheduleId(savedSchedule.getId())
                .name("VIP")
                .price(DEFAULT_SEAT_PRICE)
                .build());

        List<Long> seatIds = new ArrayList<>(seatCount);
        for (int i = 1; i <= seatCount; i++) {
            Seat seat = seatRepository.save(Seat.builder()
                    .scheduleId(savedSchedule.getId())
                    .seatGradeId(grade.getId())
                    .section("A")
                    .rowLabel("1")
                    .seatNumber(String.valueOf(i))
                    .build());
            seatIds.add(seat.getId());
        }

        return new ScenarioFixture(savedSchedule.getId(), List.copyOf(buyerIds), List.copyOf(seatIds));
    }

    /** 단일 좌석에 여러 구매자의 예약 요청을 CountDownLatch로 동시에 출발시켜 결과를 모읍니다. */
    public ConcurrencyOutcome runSingleSeatRace(ScenarioFixture fixture, Long seatId) {
        List<CreateReservationCommand> commands = fixture.buyerIds().stream()
                .map(buyerId -> CreateReservationCommand.builder()
                        .memberId(buyerId)
                        .scheduleId(fixture.scheduleId())
                        .seatIds(List.of(seatId))
                        .build())
                .toList();
        return executeConcurrently(commands);
    }

    /** 두 구매자가 서로 반대 순서의 좌석 목록을 동시에 요청할 때의 교착 상태와 부분 선점 여부를 검증합니다. */
    public ConcurrencyOutcome runCrossOrderRace(
            ScenarioFixture fixture, List<Long> firstSeatIds, List<Long> secondSeatIds) {
        if (fixture.buyerIds().size() < 2) {
            throw new IllegalArgumentException("교차 경합에는 최소 2명의 구매자가 필요합니다.");
        }
        List<CreateReservationCommand> commands = List.of(
                CreateReservationCommand.builder()
                        .memberId(fixture.buyerIds().get(0))
                        .scheduleId(fixture.scheduleId())
                        .seatIds(firstSeatIds)
                        .build(),
                CreateReservationCommand.builder()
                        .memberId(fixture.buyerIds().get(1))
                        .scheduleId(fixture.scheduleId())
                        .seatIds(secondSeatIds)
                        .build());
        return executeConcurrently(commands);
    }

    /** 특정 좌석에 연결된 활성 예약(PENDING 또는 CONFIRMED) 건수를 DB에서 직접 조회합니다. */
    public long countActiveReservationsForSeat(Long seatId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM reservation_seats rs
                JOIN reservations r ON r.id = rs.reservation_id
                WHERE rs.seat_id = ?
                  AND r.status IN ('PENDING', 'CONFIRMED')
                """, Long.class, seatId);
        return count == null ? 0L : count;
    }

    public ReservationInvariantChecker invariantChecker() {
        return invariantChecker;
    }

    private ConcurrencyOutcome executeConcurrently(List<CreateReservationCommand> commands) {
        int requestCount = commands.size();
        CountDownLatch readyLatch = new CountDownLatch(requestCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<ReservationDetail> successes = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

        try (ExecutorService executor = Executors.newFixedThreadPool(requestCount)) {
            List<Future<?>> futures = new ArrayList<>(requestCount);
            for (CreateReservationCommand command : commands) {
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        if (!startLatch.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                            failures.add(new IllegalStateException("동시 실행 시작 신호 대기 시간이 초과되었습니다."));
                            return;
                        }
                        successes.add(reservationCommandService.createReservation(command));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        failures.add(ex);
                    } catch (Throwable ex) {
                        failures.add(ex);
                    }
                }));
            }

            if (!readyLatch.await(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("모든 작업 스레드가 준비 상태에 도달하지 못했습니다.");
            }
            startLatch.countDown();

            for (Future<?> future : futures) {
                future.get(RACE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시성 테스트 실행 중 인터럽트가 발생했습니다.", ex);
        } catch (ExecutionException | java.util.concurrent.TimeoutException ex) {
            throw new IllegalStateException("동시성 테스트 작업이 제한 시간 내에 완료되지 못했습니다.", ex);
        }

        return new ConcurrencyOutcome(List.copyOf(successes), List.copyOf(failures));
    }

    private Member saveBuyer(String providerId, String email, String name) {
        return memberRepository.save(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name(name)
                .build());
    }

    private Member saveOrganizer(String providerId, String email, String name) {
        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name(name)
                .build();
        member.grantOrganizer();
        return memberRepository.save(member);
    }

    public record ScenarioFixture(Long scheduleId, List<Long> buyerIds, List<Long> seatIds) {}

    public record ConcurrencyOutcome(List<ReservationDetail> successes, List<Throwable> failures) {

        public int successCount() {
            return successes.size();
        }

        public int failureCount() {
            return failures.size();
        }
    }
}
