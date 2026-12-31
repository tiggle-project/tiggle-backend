package com.tiggle.core.reservation.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.domain.SeatStatus;
import com.tiggle.core.reservation.application.ReservationCommandService;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport;
import com.tiggle.core.reservation.support.ReservationConcurrencyTestSupport.ScenarioFixture;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "tiggle.concurrency.pessimistic.lock-timeout=200ms")
class PessimisticSeatHoldTimeoutHttpIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthTokenService authTokenService;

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
    private TransactionTemplate transactionTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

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
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("다른 트랜잭션이 좌석을 점유해 lock_timeout을 초과하면 POST /api/v1/reservations가 409와 RSV_SEAT_LOCK_TIMEOUT을 반환한다")
    void returnsConflictWithSeatLockTimeoutWhenSeatRowLockExceedsLockTimeout() throws Exception {
        ScenarioFixture fixture = testSupport.prepareScenario("pessimistic-http-timeout", 1, 1);
        Long buyerId = fixture.buyerIds().getFirst();
        Long seatId = fixture.seatIds().getFirst();
        String accessToken = authTokenService.issueTokens(buyerId).accessToken().token();

        CountDownLatch lockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseLockLatch = new CountDownLatch(1);

        ResponseEntity<String> response;
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> lockHolderFuture = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM seats WHERE id = ? FOR UPDATE", Long.class, seatId);
                lockAcquiredLatch.countDown();
                try {
                    releaseLockLatch.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("락 점유 대기가 중단되었습니다.", ex);
                }
            }));

            try {
                assertThat(lockAcquiredLatch.await(5, TimeUnit.SECONDS)).isTrue();
                response = postReservations(
                        Map.of("scheduleId", fixture.scheduleId(), "seatIds", List.of(seatId)), accessToken);
            } finally {
                releaseLockLatch.countDown();
            }

            lockHolderFuture.get(10, TimeUnit.SECONDS);
        }

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();

        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(409);
        assertThat(json.path("code").asText()).isEqualTo("RSV_SEAT_LOCK_TIMEOUT");
        assertThat(json.path("instance").asText()).isEqualTo("/api/v1/reservations");
        assertThat(json.path("detail").asText()).isNotBlank();
        assertThat(json.path("timestamp").asText()).isNotBlank();

        assertThat(seatRepository.findById(seatId).orElseThrow().getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(testSupport.countActiveReservationsForSeat(seatId)).isZero();
        testSupport.invariantChecker().assertNoViolations();
    }

    private ResponseEntity<String> postReservations(Map<String, Object> body, String accessToken) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);
        HttpEntity<String> request = new HttpEntity<>(objectMapper.writeValueAsString(body), headers);
        return restTemplate.exchange("/api/v1/reservations", HttpMethod.POST, request, String.class);
    }
}
