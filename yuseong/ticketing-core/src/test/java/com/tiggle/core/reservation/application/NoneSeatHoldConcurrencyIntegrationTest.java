package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport.ConcurrencyOutcome;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport.ScenarioFixture;
import com.tiggle.core.reservation.support.ReservationInvariantChecker;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "tiggle.concurrency.strategy=none")
class NoneSeatHoldConcurrencyIntegrationTest {

    private static final int MAX_REPRODUCTION_ATTEMPTS = 3;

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

    private ReservationConcurrencyTestSupport testSupport;

    @BeforeEach
    void setUp() {
        testSupport = new ReservationConcurrencyTestSupport(
                reservationCommandService,
                memberRepository,
                eventRepository,
                eventScheduleRepository,
                seatGradeRepository,
                seatRepository,
                reservationRepository,
                jdbcTemplate);
        testSupport.cleanup();
    }

    @Test
    @DisplayName("NONE 전략에서 단일 좌석에 50건의 동시 예약 요청을 보내면 초과 판매가 재현되고 불변식 위반이 탐지된다")
    void reproducesOversellAndDetectsInvariantViolationUnderNoneStrategy() {
        boolean oversellObserved = false;
        ConcurrencyOutcome lastOutcome = null;
        long lastActiveReservationCount = 0L;
        Map<String, Long> lastViolations = Map.of();

        // 순수 CountDownLatch 경합의 비결정성을 완화하기 위해 초과 판매가 관측될 때까지 최대 3회까지 재시도합니다.
        for (int attempt = 1; attempt <= MAX_REPRODUCTION_ATTEMPTS; attempt++) {
            testSupport.cleanup();
            ScenarioFixture fixture = testSupport.prepareScenario(
                    "none-oversell-" + attempt, ReservationConcurrencyTestSupport.DEFAULT_SINGLE_SEAT_REQUEST_COUNT, 1);
            Long targetSeatId = fixture.seatIds().getFirst();

            lastOutcome = testSupport.runSingleSeatRace(fixture, targetSeatId);
            lastActiveReservationCount = testSupport.countActiveReservationsForSeat(targetSeatId);
            lastViolations = testSupport.invariantChecker().check();

            if (lastOutcome.successCount() >= 2
                    && lastActiveReservationCount >= 2L
                    && lastViolations.getOrDefault(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 0L)
                            >= 1L) {
                oversellObserved = true;
                break;
            }
        }

        assertThat(oversellObserved)
                .as(
                        "최대 %d회 시도 내에 NONE 전략의 초과 판매가 재현되어야 합니다. lastSuccess=%d, lastFailure=%d, activeCount=%d, violations=%s",
                        MAX_REPRODUCTION_ATTEMPTS,
                        lastOutcome == null ? -1 : lastOutcome.successCount(),
                        lastOutcome == null ? -1 : lastOutcome.failureCount(),
                        lastActiveReservationCount,
                        lastViolations)
                .isTrue();
    }
}
