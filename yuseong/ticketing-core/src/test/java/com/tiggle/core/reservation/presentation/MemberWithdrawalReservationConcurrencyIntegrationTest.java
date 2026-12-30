package com.tiggle.core.reservation.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import com.tiggle.core.reservation.application.CreateReservationCommand;
import com.tiggle.core.reservation.application.ReservationCommandService;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MemberWithdrawalReservationConcurrencyIntegrationTest {

    @Autowired
    private MemberService memberService;

    @Autowired
    private ReservationCommandService reservationCommandService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private SeatGradeRepository seatGradeRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @MockitoSpyBean
    private ScheduleSeatReservationPort scheduleSeatReservationPort;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        reservationRepository.deleteAllInBatch();
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("회원 탈퇴와 예약 생성이 동시에 실행되어도 탈퇴 완료 회원이 진행 중인 예약을 보유할 수 없다")
    void preventsWithdrawnMemberFromHoldingActiveReservationDuringConcurrentExecution() throws Exception {
        Member organizer = saveOrganizer("org-wd-cc-1", "org-wd-cc-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-wd-cc-1", "buyer-wd-cc-1@tiggle.dev", "구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "동시 탈퇴 경합 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        CountDownLatch holdCompletedLatch = new CountDownLatch(1);
        CountDownLatch withdrawFinishedLatch = new CountDownLatch(1);
        AtomicBoolean lockWaitDetected = new AtomicBoolean(false);

        doAnswer(invocation -> {
                    Object result = invocation.callRealMethod();
                    holdCompletedLatch.countDown();
                    // 탈퇴 트랜잭션이 같은 회원 행 잠금을 기다리는 상태에 진입한 것을 확인하는 즉시 예약 트랜잭션을 커밋합니다.
                    lockWaitDetected.set(awaitRowLockContention(withdrawFinishedLatch, Duration.ofSeconds(2)));
                    return result;
                })
                .when(scheduleSeatReservationPort)
                .holdSeats(any(HoldSeatsCommand.class));

        AtomicReference<Throwable> createError = new AtomicReference<>();
        AtomicReference<Throwable> withdrawError = new AtomicReference<>();
        AuthenticatedMember authenticatedBuyer = new AuthenticatedMember(
                buyer.getId(), buyer.getRole(), "jti-wd-cc-1", Instant.now().plusSeconds(300));
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(buyer.getId())
                .scheduleId(schedule.getId())
                .seatIds(List.of(seat.getId()))
                .build();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> createFuture = executor.submit(() -> {
                try {
                    reservationCommandService.createReservation(command);
                } catch (Throwable throwable) {
                    createError.set(throwable);
                } finally {
                    holdCompletedLatch.countDown();
                }
            });

            Future<?> withdrawFuture = executor.submit(() -> {
                try {
                    assertThat(holdCompletedLatch.await(5, TimeUnit.SECONDS)).isTrue();
                    memberService.withdrawMe(authenticatedBuyer);
                } catch (Throwable throwable) {
                    withdrawError.set(throwable);
                } finally {
                    withdrawFinishedLatch.countDown();
                }
            });

            createFuture.get(10, TimeUnit.SECONDS);
            withdrawFuture.get(10, TimeUnit.SECONDS);
        }

        Member reloadedMember = memberRepository.findById(buyer.getId()).orElseThrow();
        Seat reloadedSeat = seatRepository.findById(seat.getId()).orElseThrow();
        long activeReservationCount = reservationRepository.findAll().stream()
                .filter(reservation -> reservation.getMemberId().equals(buyer.getId()))
                .filter(reservation -> ReservationStatus.activeStatuses().contains(reservation.getStatus()))
                .count();

        assertThat(lockWaitDetected.get())
                .as("탈퇴 트랜잭션이 회원 행 잠금을 기다리는 상태로 직렬화되어야 합니다.")
                .isTrue();
        assertThat(createError.get()).as("선행 예약 생성 트랜잭션은 예외 없이 커밋되어야 합니다.").isNull();
        assertThat(reloadedMember.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(activeReservationCount).isEqualTo(1L);
        assertThat(reloadedSeat.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(withdrawError.get())
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).getErrorCode())
                .isEqualTo(ReservationErrorCode.ACTIVE_RESERVATION_EXISTS);
    }

    /** 고정 장시간 대기 대신 PostgreSQL의 미부여 잠금을 짧게 폴링해 탈퇴 스레드의 행 잠금 대기 진입을 감지합니다. */
    private boolean awaitRowLockContention(CountDownLatch withdrawFinishedLatch, Duration timeout)
            throws InterruptedException {
        long deadlineNanos = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadlineNanos) {
            Integer waitingLocks = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*)
                    FROM pg_locks
                    WHERE NOT granted
                      AND locktype IN ('transactionid', 'tuple')
                    """, Integer.class);
            if (waitingLocks != null && waitingLocks > 0) {
                return true;
            }
            if (withdrawFinishedLatch.await(20, TimeUnit.MILLISECONDS)) {
                return false;
            }
        }
        return false;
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

    private Event saveEvent(Long organizerId, String title) {
        return eventRepository.save(Event.builder()
                .organizerId(organizerId)
                .title(title)
                .description(title + " 설명입니다.")
                .venue("올림픽공원 KSPO DOME")
                .category(EventCategory.CONCERT)
                .build());
    }

    private EventSchedule saveOpenSchedule(Long eventId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant pastBase = now.minusSeconds(120);
        EventSchedule schedule = EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(now.plusSeconds(86400 * 5))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(now.plusSeconds(86400 * 4))
                .now(pastBase)
                .build();
        schedule.open();
        return eventScheduleRepository.save(schedule);
    }

    private Seat saveSeatWithGrade(
            Long scheduleId, String gradeName, int price, String section, String rowLabel, String seatNumber) {
        SeatGrade grade = seatGradeRepository.save(SeatGrade.builder()
                .scheduleId(scheduleId)
                .name(gradeName)
                .price(price)
                .build());
        return seatRepository.save(Seat.builder()
                .scheduleId(scheduleId)
                .seatGradeId(grade.getId())
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .build());
    }
}
