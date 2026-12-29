package com.tiggle.core.organizer.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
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
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizerScheduleIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private SeatGradeRepository seatGradeRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private EventImageRepository eventImageRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        restTemplate.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventImageRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("소유 주최자가 유효한 시각 조건(salesCloseAt == performanceAt 경계 포함)으로 회차를 등록하면 201 Created와 SCHEDULED 회차를 반환한다")
    void createsScheduleAsOwner() throws Exception {
        Member organizer = saveOrganizer("org-sched-1", "org-sched-1@tiggle.dev", "주최자1");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant salesOpenAt = base.plusSeconds(3600);
        Instant performanceAt = base.plusSeconds(7200);
        String body = """
                {
                  "performanceAt": "%s",
                  "salesOpenAt": "%s",
                  "salesCloseAt": "%s"
                }
                """.formatted(performanceAt, salesOpenAt, performanceAt);

        ResponseEntity<String> response = postSchedule(event.getId(), body, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getHeaders().getLocation()).hasToString("/api/v1/events/" + event.getId());
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("id").asLong()).isPositive();
        assertThat(json.path("eventId").asLong()).isEqualTo(event.getId());
        assertThat(Instant.parse(json.path("performanceAt").asText())).isEqualTo(performanceAt);
        assertThat(Instant.parse(json.path("salesOpenAt").asText())).isEqualTo(salesOpenAt);
        assertThat(Instant.parse(json.path("salesCloseAt").asText())).isEqualTo(performanceAt);
        assertThat(json.path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(json.path("createdAt").asText()).isNotBlank();
        assertThat(json.path("updatedAt").asText()).isNotBlank();
        assertThat(json.has("version")).isFalse();
    }

    @Test
    @DisplayName("시각 선후 정책을 위반하거나 필수 시각이 누락된 회차 등록 요청은 400 Bad Request로 거절한다")
    void rejectsInvalidScheduleTimeAndMissingFields() throws Exception {
        Member organizer = saveOrganizer("org-sched-2", "org-sched-2@tiggle.dev", "주최자2");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        String pastOpenBody = """
                {
                  "performanceAt": "%s",
                  "salesOpenAt": "%s",
                  "salesCloseAt": "%s"
                }
                """.formatted(base.plusSeconds(7200), base.minusSeconds(60), base.plusSeconds(3600));
        ResponseEntity<String> pastOpenResponse = postSchedule(event.getId(), pastOpenBody, token);
        assertThat(pastOpenResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(pastOpenResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_SCHEDULE_TIME");

        String closeBeforeOpenBody =
                """
                {
                  "performanceAt": "%s",
                  "salesOpenAt": "%s",
                  "salesCloseAt": "%s"
                }
                """.formatted(base.plusSeconds(10800), base.plusSeconds(7200), base.plusSeconds(3600));
        ResponseEntity<String> closeBeforeOpenResponse = postSchedule(event.getId(), closeBeforeOpenBody, token);
        assertThat(closeBeforeOpenResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(closeBeforeOpenResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_SCHEDULE_TIME");

        String closeAfterPerformanceBody =
                """
                {
                  "performanceAt": "%s",
                  "salesOpenAt": "%s",
                  "salesCloseAt": "%s"
                }
                """.formatted(base.plusSeconds(7200), base.plusSeconds(3600), base.plusSeconds(7260));
        ResponseEntity<String> closeAfterPerfResponse = postSchedule(event.getId(), closeAfterPerformanceBody, token);
        assertThat(closeAfterPerfResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(closeAfterPerfResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_SCHEDULE_TIME");

        ResponseEntity<String> missingFieldResponse = postSchedule(event.getId(), "{}", token);
        assertThat(missingFieldResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode missingJson = objectMapper.readTree(missingFieldResponse.getBody());
        assertThat(missingJson.path("code").asText()).isEqualTo("COMMON_INVALID_INPUT");
        assertThat(missingJson.path("errors").size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("다른 주최자, BUYER, 비인증 사용자, 미존재 행사에 대한 회차 등록 요청은 각각 403, 403, 401, 404를 반환한다")
    void rejectsUnauthorizedForbiddenAndNotFoundScheduleCreation() throws Exception {
        Member owner = saveOrganizer("org-sched-owner", "org-sched-owner@tiggle.dev", "소유자");
        Member otherOrganizer = saveOrganizer("org-sched-other", "org-sched-other@tiggle.dev", "타주최자");
        Member buyer = saveBuyer("buyer-sched-1", "buyer-sched-1@tiggle.dev", "구매자");
        Event event = saveEvent(owner.getId());

        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String validBody = """
                {
                  "performanceAt": "%s",
                  "salesOpenAt": "%s",
                  "salesCloseAt": "%s"
                }
                """.formatted(base.plusSeconds(10800), base.plusSeconds(3600), base.plusSeconds(7200));

        ResponseEntity<String> otherOrgResponse =
                postSchedule(event.getId(), validBody, issueAccessToken(otherOrganizer));
        assertThat(otherOrgResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper
                        .readTree(otherOrgResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_EVENT_FORBIDDEN");

        ResponseEntity<String> buyerResponse = postSchedule(event.getId(), validBody, issueAccessToken(buyer));
        assertThat(buyerResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(buyerResponse.getBody()).path("code").asText())
                .isEqualTo("AUTH_ACCESS_DENIED");

        ResponseEntity<String> unauthResponse = postSchedule(event.getId(), validBody, null);
        assertProblemDetail(unauthResponse, HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED");

        ResponseEntity<String> notFoundResponse = postSchedule(999_999L, validBody, issueAccessToken(owner));
        assertThat(notFoundResponse.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(objectMapper
                        .readTree(notFoundResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_EVENT_NOT_FOUND");
    }

    @Test
    @DisplayName("소유 주최자가 SCHEDULED 회차에 좌석을 일괄 등록하고 재등록하면 고아 행 없이 정확히 전체 교체된다")
    void replacesSeatLayoutAndOverwritesWithoutOrphans() throws Exception {
        Member organizer = saveOrganizer("org-seat-1", "org-seat-1@tiggle.dev", "주최자1");
        Event event = saveEvent(organizer.getId());
        EventSchedule schedule = saveScheduledSchedule(event.getId());
        String token = issueAccessToken(organizer);

        String initialBody = """
                {
                  "grades": [
                    { "name": "VIP", "price": 150000 },
                    { "name": "R", "price": 110000 },
                    { "name": "S", "price": 80000 }
                  ],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" },
                    { "section": "A", "rowLabel": "1", "seatNumber": "2", "gradeName": "VIP" },
                    { "section": "B", "rowLabel": "2", "seatNumber": "1", "gradeName": "R" }
                  ]
                }
                """;

        ResponseEntity<String> initialResponse = putSeatLayout(schedule.getId(), initialBody, token);

        assertThat(initialResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode initialJson = objectMapper.readTree(initialResponse.getBody());
        assertThat(initialJson.path("scheduleId").asLong()).isEqualTo(schedule.getId());
        assertThat(initialJson.path("totalSeatCount").asInt()).isEqualTo(3);
        assertThat(initialJson.path("grades")).hasSize(3);
        assertThat(initialJson.path("grades").get(0).path("name").asText()).isEqualTo("VIP");
        assertThat(initialJson.path("grades").get(0).path("seatCount").asInt()).isEqualTo(2);
        assertThat(initialJson.path("grades").get(1).path("name").asText()).isEqualTo("R");
        assertThat(initialJson.path("grades").get(1).path("seatCount").asInt()).isEqualTo(1);
        assertThat(initialJson.path("grades").get(2).path("name").asText()).isEqualTo("S");
        assertThat(initialJson.path("grades").get(2).path("seatCount").asInt()).isEqualTo(0);
        assertThat(seatGradeRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .hasSize(3);
        assertThat(seatRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .hasSize(3);

        String replacedBody = """
                {
                  "grades": [
                    { "name": "STANDING", "price": 99000 }
                  ],
                  "seats": [
                    { "section": "FLOOR", "rowLabel": "1", "seatNumber": "1", "gradeName": "STANDING" },
                    { "section": "FLOOR", "rowLabel": "1", "seatNumber": "2", "gradeName": "STANDING" }
                  ]
                }
                """;

        ResponseEntity<String> replacedResponse = putSeatLayout(schedule.getId(), replacedBody, token);

        assertThat(replacedResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode replacedJson = objectMapper.readTree(replacedResponse.getBody());
        assertThat(replacedJson.path("totalSeatCount").asInt()).isEqualTo(2);
        assertThat(replacedJson.path("grades")).hasSize(1);
        assertThat(replacedJson.path("grades").get(0).path("name").asText()).isEqualTo("STANDING");
        assertThat(replacedJson.path("grades").get(0).path("price").asInt()).isEqualTo(99000);
        assertThat(replacedJson.path("grades").get(0).path("seatCount").asInt()).isEqualTo(2);

        List<SeatGrade> storedGrades = seatGradeRepository.findByScheduleIdOrderByIdAsc(schedule.getId());
        List<Seat> storedSeats = seatRepository.findByScheduleIdOrderByIdAsc(schedule.getId());
        assertThat(storedGrades).hasSize(1);
        assertThat(storedGrades.getFirst().getName()).isEqualTo("STANDING");
        assertThat(storedSeats).hasSize(2);
        assertThat(storedSeats)
                .extracting(Seat::getSeatGradeId)
                .containsOnly(storedGrades.getFirst().getId());

        EventSchedule reloadedSchedule =
                eventScheduleRepository.findById(schedule.getId()).orElseThrow();
        assertThat(reloadedSchedule.getVersion()).isEqualTo(2L);
    }

    @Test
    @DisplayName("중복 좌석, 중복 등급명, 미정의 등급 참조, 0 이하 가격, 빈 목록은 400 Bad Request로 거절한다")
    void rejectsInvalidSeatLayoutInputs() throws Exception {
        Member organizer = saveOrganizer("org-seat-2", "org-seat-2@tiggle.dev", "주최자2");
        Event event = saveEvent(organizer.getId());
        EventSchedule schedule = saveScheduledSchedule(event.getId());
        String token = issueAccessToken(organizer);

        String duplicateSeatBody = """
                {
                  "grades": [{ "name": "VIP", "price": 150000 }],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" },
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" }
                  ]
                }
                """;
        ResponseEntity<String> duplicateSeatRes = putSeatLayout(schedule.getId(), duplicateSeatBody, token);
        assertThat(duplicateSeatRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(duplicateSeatRes.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_SEAT_INPUT");

        String duplicateGradeBody = """
                {
                  "grades": [
                    { "name": "VIP", "price": 150000 },
                    { "name": "VIP", "price": 120000 }
                  ],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" }
                  ]
                }
                """;
        ResponseEntity<String> duplicateGradeRes = putSeatLayout(schedule.getId(), duplicateGradeBody, token);
        assertThat(duplicateGradeRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(duplicateGradeRes.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_SEAT_GRADE_INPUT");

        String unknownGradeBody = """
                {
                  "grades": [{ "name": "VIP", "price": 150000 }],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "R" }
                  ]
                }
                """;
        ResponseEntity<String> unknownGradeRes = putSeatLayout(schedule.getId(), unknownGradeBody, token);
        assertThat(unknownGradeRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(unknownGradeRes.getBody()).path("code").asText())
                .isEqualTo("ORG_INVALID_SEAT_INPUT");

        String nonPositivePriceBody = """
                {
                  "grades": [{ "name": "VIP", "price": 0 }],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" }
                  ]
                }
                """;
        ResponseEntity<String> nonPositivePriceRes = putSeatLayout(schedule.getId(), nonPositivePriceBody, token);
        assertThat(nonPositivePriceRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(nonPositivePriceRes.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("COMMON_INVALID_INPUT");

        String emptyListsBody = """
                {
                  "grades": [],
                  "seats": []
                }
                """;
        ResponseEntity<String> emptyListsRes = putSeatLayout(schedule.getId(), emptyListsBody, token);
        assertThat(emptyListsRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(emptyListsRes.getBody()).path("code").asText())
                .isEqualTo("COMMON_INVALID_INPUT");
    }

    @Test
    @DisplayName("등급 21개 또는 좌석 20,001석 요청은 HTTP 400과 COMMON_INVALID_INPUT 및 errors 필드로 거절한다")
    void rejectsSeatLayoutExceedingGradeOrSeatLimits() throws Exception {
        Member organizer = saveOrganizer("org-seat-limit", "org-seat-limit@tiggle.dev", "주최자상한");
        Event event = saveEvent(organizer.getId());
        EventSchedule schedule = saveScheduledSchedule(event.getId());
        String token = issueAccessToken(organizer);

        ReplaceSeatLayoutRequest tooManyGradesRequest = new ReplaceSeatLayoutRequest(
                IntStream.rangeClosed(1, 21)
                        .mapToObj(i -> new ReplaceSeatLayoutRequest.SeatGradeItem("GRADE-" + i, 100_000))
                        .toList(),
                List.of(new ReplaceSeatLayoutRequest.SeatItem("A", "1", "1", "GRADE-1")));
        ResponseEntity<String> gradeLimitRes =
                putSeatLayout(schedule.getId(), objectMapper.writeValueAsString(tooManyGradesRequest), token);

        assertThat(gradeLimitRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(gradeLimitRes.getHeaders().getContentType()).isNotNull();
        assertThat(gradeLimitRes.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode gradeLimitJson = objectMapper.readTree(gradeLimitRes.getBody());
        assertThat(gradeLimitJson.path("code").asText()).isEqualTo("COMMON_INVALID_INPUT");
        assertThat(gradeLimitJson.path("errors")).isNotEmpty();
        assertThat(gradeLimitJson.path("errors").findValuesAsText("field")).contains("grades");

        ReplaceSeatLayoutRequest tooManySeatsRequest = new ReplaceSeatLayoutRequest(
                List.of(new ReplaceSeatLayoutRequest.SeatGradeItem("VIP", 150_000)),
                IntStream.rangeClosed(1, 20_001)
                        .mapToObj(i -> new ReplaceSeatLayoutRequest.SeatItem(
                                "A", String.valueOf((i - 1) / 100 + 1), String.valueOf((i - 1) % 100 + 1), "VIP"))
                        .toList());
        ResponseEntity<String> seatLimitRes =
                putSeatLayout(schedule.getId(), objectMapper.writeValueAsString(tooManySeatsRequest), token);

        assertThat(seatLimitRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(seatLimitRes.getHeaders().getContentType()).isNotNull();
        assertThat(seatLimitRes.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode seatLimitJson = objectMapper.readTree(seatLimitRes.getBody());
        assertThat(seatLimitJson.path("code").asText()).isEqualTo("COMMON_INVALID_INPUT");
        assertThat(seatLimitJson.path("errors")).isNotEmpty();
        assertThat(seatLimitJson.path("errors").findValuesAsText("field")).contains("seats");

        assertThat(seatGradeRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .isEmpty();
        assertThat(seatRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .isEmpty();
    }

    @Test
    @DisplayName("OPEN 또는 CLOSED 상태의 회차에 좌석 일괄 등록을 시도하면 409 Conflict로 거절한다")
    void rejectsSeatLayoutReplacementOnOpenOrClosedSchedule() throws Exception {
        Member organizer = saveOrganizer("org-seat-3", "org-seat-3@tiggle.dev", "주최자3");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);
        String body = validSeatLayoutJson();

        EventSchedule openSchedule = saveScheduledSchedule(event.getId());
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        ResponseEntity<String> openRes = putSeatLayout(openSchedule.getId(), body, token);
        assertThat(openRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(openRes.getBody()).path("code").asText())
                .isEqualTo("ORG_SEAT_LAYOUT_NOT_MODIFIABLE");

        EventSchedule closedSchedule = saveScheduledSchedule(event.getId());
        closedSchedule.close();
        eventScheduleRepository.save(closedSchedule);

        ResponseEntity<String> closedRes = putSeatLayout(closedSchedule.getId(), body, token);
        assertThat(closedRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(closedRes.getBody()).path("code").asText())
                .isEqualTo("ORG_SEAT_LAYOUT_NOT_MODIFIABLE");
    }

    @Test
    @DisplayName("DB 상태가 아직 SCHEDULED라도 예매 오픈 시각이 도래한 회차의 좌석 일괄 교체는 409 Conflict로 거절한다")
    void rejectsSeatLayoutReplacementWhenSalesOpenAtReachedEvenIfStatusIsScheduled() throws Exception {
        Member organizer = saveOrganizer("org-seat-due", "org-seat-due@tiggle.dev", "주최자정각");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        Instant pastBase = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(120);
        EventSchedule dueSchedule = eventScheduleRepository.save(EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(pastBase.plusSeconds(10800))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(pastBase.plusSeconds(7200))
                .now(pastBase)
                .build());

        ResponseEntity<String> response = putSeatLayout(dueSchedule.getId(), validSeatLayoutJson(), token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("ORG_SEAT_LAYOUT_NOT_MODIFIABLE");
    }

    @Test
    @DisplayName("다른 주최자, BUYER, 비인증 사용자, 미존재 회차에 대한 좌석 일괄 등록 요청은 각각 403, 403, 401, 404를 반환한다")
    void rejectsUnauthorizedForbiddenAndNotFoundSeatLayoutReplacement() throws Exception {
        Member owner = saveOrganizer("org-seat-owner", "org-seat-owner@tiggle.dev", "소유자");
        Member otherOrganizer = saveOrganizer("org-seat-other", "org-seat-other@tiggle.dev", "타주최자");
        Member buyer = saveBuyer("buyer-seat-1", "buyer-seat-1@tiggle.dev", "구매자");
        Event event = saveEvent(owner.getId());
        EventSchedule schedule = saveScheduledSchedule(event.getId());
        String body = validSeatLayoutJson();

        ResponseEntity<String> otherOrgRes = putSeatLayout(schedule.getId(), body, issueAccessToken(otherOrganizer));
        assertThat(otherOrgRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(otherOrgRes.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_FORBIDDEN");

        ResponseEntity<String> buyerRes = putSeatLayout(schedule.getId(), body, issueAccessToken(buyer));
        assertThat(buyerRes.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(buyerRes.getBody()).path("code").asText())
                .isEqualTo("AUTH_ACCESS_DENIED");

        ResponseEntity<String> unauthRes = putSeatLayout(schedule.getId(), body, null);
        assertProblemDetail(unauthRes, HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED");

        ResponseEntity<String> notFoundRes = putSeatLayout(999_999L, body, issueAccessToken(owner));
        assertThat(notFoundRes.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(objectMapper.readTree(notFoundRes.getBody()).path("code").asText())
                .isEqualTo("ORG_SCHEDULE_NOT_FOUND");
    }

    @Test
    @DisplayName("좌석 교체 중 다른 트랜잭션이 같은 회차를 동시에 수정하면 OPTIMISTIC_FORCE_INCREMENT로 낙관적 락 충돌이 발생한다")
    void detectsConcurrentScheduleModificationViaOptimisticForceIncrement() {
        Member organizer = saveOrganizer("org-seat-lock", "org-seat-lock@tiggle.dev", "주최자락");
        Event event = saveEvent(organizer.getId());
        EventSchedule saved = saveScheduledSchedule(event.getId());
        String token = issueAccessToken(organizer);

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outerTx.executeWithoutResult(status -> {
                    EventSchedule staleSchedule =
                            eventScheduleRepository.findById(saved.getId()).orElseThrow();

                    ResponseEntity<String> concurrentReplace =
                            putSeatLayout(saved.getId(), validSeatLayoutJson(), token);
                    assertThat(concurrentReplace.getStatusCode()).isEqualTo(HttpStatus.OK);

                    staleSchedule.open();
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        EventSchedule reloaded = eventScheduleRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getVersion()).isEqualTo(1L);
        assertThat(seatRepository.findByScheduleIdOrderByIdAsc(saved.getId())).hasSize(1);
    }

    @Test
    @DisplayName("실제 HTTP 좌석 일괄 교체 요청이 낙관적 락 충돌을 만나면 GlobalExceptionHandler가 409 COMMON_CONFLICT ProblemDetail을 반환한다")
    void returnsHttp409CommonConflictWhenSeatLayoutOptimisticLockFails() throws Exception {
        Member organizer = saveOrganizer("org-seat-http-409", "org-seat-http-409@tiggle.dev", "주최자409");
        Event event = saveEvent(organizer.getId());
        EventSchedule saved = saveScheduledSchedule(event.getId());
        String token = issueAccessToken(organizer);

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<ResponseEntity<String>> putFuture;
        try {
            // 선행 트랜잭션이 행 잠금을 유지한 상태에서 HTTP PUT 요청이 UPDATE 단계까지 진입해 대기하도록 동기화합니다.
            putFuture = outerTx.execute(status -> {
                jdbcTemplate.queryForObject(
                        "SELECT id FROM event_schedules WHERE id = ? FOR UPDATE", Long.class, saved.getId());

                Future<ResponseEntity<String>> future =
                        executor.submit(() -> putSeatLayout(saved.getId(), validSeatLayoutJson(), token));

                awaitTransactionLockWait();
                jdbcTemplate.update("UPDATE event_schedules SET version = version + 1 WHERE id = ?", saved.getId());
                return future;
            });

            ResponseEntity<String> response = putFuture.get(10, TimeUnit.SECONDS);

            assertProblemDetail(response, HttpStatus.CONFLICT, "COMMON_CONFLICT");
            assertThat(objectMapper.readTree(response.getBody()).path("status").asInt())
                    .isEqualTo(409);
            assertThat(seatRepository.findByScheduleIdOrderByIdAsc(saved.getId()))
                    .isEmpty();
        } finally {
            executor.shutdownNow();
        }
    }

    private void awaitTransactionLockWait() {
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadlineNanos) {
            Integer waitingCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_stat_activity "
                            + "WHERE datname = current_database() "
                            + "AND pid <> pg_backend_pid() "
                            + "AND wait_event_type = 'Lock' "
                            + "AND wait_event = 'transactionid'",
                    Integer.class);
            if (waitingCount != null && waitingCount > 0) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("낙관적 락 대기 동기화 중 인터럽트가 발생했습니다.", ex);
            }
        }
        throw new AssertionError("제한 시간 안에 HTTP 요청의 UPDATE 행 잠금 대기를 감지하지 못했습니다.");
    }

    private void assertProblemDetail(ResponseEntity<String> response, HttpStatus expectedStatus, String expectedCode)
            throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(expectedStatus);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo(expectedCode);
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

    private Event saveEvent(Long organizerId) {
        return eventRepository.save(Event.builder()
                .organizerId(organizerId)
                .title("티글 콘서트")
                .description("연말 단독 콘서트입니다.")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build());
    }

    private EventSchedule saveScheduledSchedule(Long eventId) {
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(base.plusSeconds(10800))
                .salesOpenAt(base.plusSeconds(3600))
                .salesCloseAt(base.plusSeconds(7200))
                .now(base)
                .build());
    }

    private String validSeatLayoutJson() {
        return """
                {
                  "grades": [{ "name": "VIP", "price": 150000 }],
                  "seats": [
                    { "section": "A", "rowLabel": "1", "seatNumber": "1", "gradeName": "VIP" }
                  ]
                }
                """;
    }

    private String issueAccessToken(Member member) {
        return authTokenService.issueTokens(member.getId()).accessToken().token();
    }

    private ResponseEntity<String> postSchedule(Long eventId, String jsonBody, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(
                "/api/v1/organizer/events/" + eventId + "/schedules",
                HttpMethod.POST,
                new HttpEntity<>(jsonBody, headers),
                String.class);
    }

    private ResponseEntity<String> putSeatLayout(Long scheduleId, String jsonBody, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(
                "/api/v1/organizer/schedules/" + scheduleId + "/seats",
                HttpMethod.PUT,
                new HttpEntity<>(jsonBody, headers),
                String.class);
    }
}
