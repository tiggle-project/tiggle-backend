package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.infrastructure.ConcurrencyProperties;
import com.tiggle.core.reservation.infrastructure.PessimisticSeatHoldStrategy;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport.ConcurrencyOutcome;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport.ScenarioFixture;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PessimisticSeatHoldConcurrencyIntegrationTest {

    private static final int CROSS_ORDER_REPEAT_COUNT = 5;

    @Autowired
    private ReservationSeatHoldStrategy reservationSeatHoldStrategy;

    @Autowired
    private ConcurrencyProperties concurrencyProperties;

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
    @DisplayName("별도 설정 없이 기동하면 비관적 락 전략이 기본 빈으로 등록되고 대기 시간 기본값은 3초이다")
    void registersPessimisticStrategyAsDefaultWithThreeSecondTimeout() {
        assertThat(reservationSeatHoldStrategy).isInstanceOf(PessimisticSeatHoldStrategy.class);
        assertThat(concurrencyProperties.pessimistic().lockTimeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("PESSIMISTIC 전략으로 단일 좌석에 50건의 동시 요청을 3회 반복하면 매 회차 1건만 성공하고 불변식 위반이 0건이다")
    void preventsOversellingAcrossThreeRoundsOfSingleSeatRace() {
        for (int round = 1; round <= ReservationConcurrencyTestSupport.DEFAULT_REPEAT_COUNT; round++) {
            testSupport.cleanup();
            ScenarioFixture fixture = testSupport.prepareScenario(
                    "pessimistic-single-r" + round,
                    ReservationConcurrencyTestSupport.DEFAULT_SINGLE_SEAT_REQUEST_COUNT,
                    1);
            Long seatId = fixture.seatIds().getFirst();

            ConcurrencyOutcome outcome = testSupport.runSingleSeatRace(fixture, seatId);

            assertThat(outcome.successCount()).as("회차 %d의 성공 건수", round).isEqualTo(1);
            assertThat(outcome.failureCount()).as("회차 %d의 실패 건수", round).isEqualTo(49);
            assertThat(outcome.failures())
                    .allSatisfy(failure -> assertThat(failure)
                            .isInstanceOf(BusinessException.class)
                            .extracting(ex -> ((BusinessException) ex).getErrorCode())
                            .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE));
            assertThat(testSupport.countActiveReservationsForSeat(seatId)).isEqualTo(1L);
            testSupport.invariantChecker().assertNoViolations();
        }
    }

    @Test
    @DisplayName("PESSIMISTIC 전략에서 다중 좌석을 반대 순서로 동시에 요청해도 교착 상태와 부분 선점이 발생하지 않는다")
    void preventsDeadlockAndPartialHoldInCrossOrderRace() {
        for (int round = 1; round <= CROSS_ORDER_REPEAT_COUNT; round++) {
            testSupport.cleanup();
            ScenarioFixture fixture = testSupport.prepareScenario("pessimistic-cross-r" + round, 2, 2);
            Long firstSeatId = fixture.seatIds().get(0);
            Long secondSeatId = fixture.seatIds().get(1);

            ConcurrencyOutcome outcome = testSupport.runCrossOrderRace(
                    fixture, List.of(firstSeatId, secondSeatId), List.of(secondSeatId, firstSeatId));

            assertThat(outcome.successCount()).as("교차 경합 회차 %d의 성공 건수", round).isEqualTo(1);
            assertThat(outcome.failureCount()).as("교차 경합 회차 %d의 실패 건수", round).isEqualTo(1);
            assertThat(outcome.successes().getFirst().seats()).hasSize(2);
            assertThat(outcome.failures().getFirst())
                    .isInstanceOf(BusinessException.class)
                    .extracting(ex -> ((BusinessException) ex).getErrorCode())
                    .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
            assertThat(testSupport.countActiveReservationsForSeat(firstSeatId)).isEqualTo(1L);
            assertThat(testSupport.countActiveReservationsForSeat(secondSeatId)).isEqualTo(1L);
            testSupport.invariantChecker().assertNoViolations();
        }
    }

    @Test
    @DisplayName("비관적 락의 예약 트랜잭션이 끝난 뒤에는 커넥션의 lock_timeout이 기본값 0으로 자동 복원된다")
    void restoresLockTimeoutAfterTransactionCompletes() {
        ScenarioFixture fixture = testSupport.prepareScenario("pessimistic-timeout-restore", 1, 1);
        CreateReservationCommand command = CreateReservationCommand.builder()
                .memberId(fixture.buyerIds().getFirst())
                .scheduleId(fixture.scheduleId())
                .seatIds(fixture.seatIds())
                .build();

        reservationCommandService.createReservation(command);

        String currentLockTimeout = jdbcTemplate.queryForObject("SHOW lock_timeout", String.class);
        assertThat(currentLockTimeout).isEqualTo("0");
    }
}
