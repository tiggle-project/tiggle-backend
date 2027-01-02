package com.tiggle.core.reservation.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.organizer.api.HoldSeatsCommand;
import com.tiggle.core.organizer.api.ScheduleSeatReservationPort;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "tiggle.concurrency.strategy=optimistic",
            "tiggle.concurrency.optimistic.initial-backoff=1ms",
            "tiggle.concurrency.optimistic.max-backoff=5ms"
        })
class OptimisticSeatHoldConflictHttpIntegrationTest {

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
    private PlatformTransactionManager transactionManager;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @MockitoSpyBean
    private ScheduleSeatReservationPort scheduleSeatReservationPort;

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
    @DisplayName("실제 DB 버전 충돌이 최대 재시도 3회를 모두 소진하면 POST /api/v1/reservations가 409와 RSV_SEAT_LOCK_CONFLICT를 반환한다")
    void returnsConflictWithSeatLockConflictWhenOptimisticRetriesAreExhausted() throws Exception {
        ScenarioFixture fixture = testSupport.prepareScenario("optimistic-http-conflict", 1, 1);
        Long buyerId = fixture.buyerIds().getFirst();
        Long seatId = fixture.seatIds().getFirst();
        String accessToken = authTokenService.issueTokens(buyerId).accessToken().token();

        TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
        requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // 각 시도의 커밋 시점에 실제 Hibernate @Version 충돌이 발생하도록 좌석 선점 직후 별도 트랜잭션으로 버전을 증가시킵니다.
        doAnswer(invocation -> {
                    Object result = invocation.callRealMethod();
                    requiresNewTx.executeWithoutResult(status ->
                            jdbcTemplate.update("UPDATE seats SET version = version + 1 WHERE id = ?", seatId));
                    return result;
                })
                .when(scheduleSeatReservationPort)
                .holdSeats(any(HoldSeatsCommand.class));

        ResponseEntity<String> response =
                postReservations(Map.of("scheduleId", fixture.scheduleId(), "seatIds", List.of(seatId)), accessToken);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();

        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(409);
        assertThat(json.path("code").asText()).isEqualTo("RSV_SEAT_LOCK_CONFLICT");
        assertThat(json.path("instance").asText()).isEqualTo("/api/v1/reservations");
        assertThat(json.path("detail").asText()).isNotBlank();
        assertThat(json.path("timestamp").asText()).isNotBlank();

        verify(scheduleSeatReservationPort, times(4)).holdSeats(any(HoldSeatsCommand.class));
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
