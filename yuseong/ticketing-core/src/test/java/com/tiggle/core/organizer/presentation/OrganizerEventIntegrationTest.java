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
import com.tiggle.core.organizer.application.EventScheduleStatusTransitionService;
import com.tiggle.core.organizer.application.OrganizerEventCommandService;
import com.tiggle.core.organizer.application.ScheduleStatusTransitionResult;
import com.tiggle.core.organizer.application.UpdateEventCommand;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.EventUpdateSpec;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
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
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizerEventIntegrationTest {

    private static final String ORGANIZER_EVENTS_PATH = "/api/v1/organizer/events";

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
    private OrganizerEventCommandService organizerEventCommandService;

    @Autowired
    private EventScheduleStatusTransitionService transitionService;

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
    @DisplayName("ORGANIZER가 유효한 요청으로 행사를 등록하면 201 Created, Location 헤더, 생성된 행사 정보를 반환한다")
    void createsEventAsOrganizer() throws Exception {
        Member organizer = saveOrganizer("org-create-1", "org-create-1@tiggle.dev", "주최자1");
        String token = issueAccessToken(organizer);
        String body = """
                {
                  "title": "티글 락 페스티벌",
                  "description": "여름 대표 락 페스티벌입니다.",
                  "venue": "잠실 주경기장",
                  "category": "FESTIVAL"
                }
                """;

        ResponseEntity<String> response = postEvent(body, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode json = objectMapper.readTree(response.getBody());
        long createdId = json.path("id").asLong();
        assertThat(createdId).isPositive();
        assertThat(response.getHeaders().getLocation()).hasToString("/api/v1/events/" + createdId);
        assertThat(json.path("organizerId").asLong()).isEqualTo(organizer.getId());
        assertThat(json.path("title").asText()).isEqualTo("티글 락 페스티벌");
        assertThat(json.path("description").asText()).isEqualTo("여름 대표 락 페스티벌입니다.");
        assertThat(json.path("venue").asText()).isEqualTo("잠실 주경기장");
        assertThat(json.path("category").asText()).isEqualTo("FESTIVAL");
        assertThat(json.path("createdAt").asText()).isNotBlank();
        assertThat(json.path("updatedAt").asText()).isNotBlank();
        assertThat(json.has("version")).isFalse();
    }

    @Test
    @DisplayName("BUYER나 비인증 사용자가 행사 등록 또는 수정을 호출하면 각각 403 Forbidden, 401 Unauthorized를 반환한다")
    void rejectsBuyerAndUnauthenticatedAccess() throws Exception {
        Member organizer = saveOrganizer("org-auth-1", "org-auth-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-auth-1", "buyer-auth-1@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId());
        String buyerToken = issueAccessToken(buyer);
        String createBody = """
                {
                  "title": "공연",
                  "description": "설명",
                  "venue": "장소",
                  "category": "CONCERT"
                }
                """;
        String patchBody = """
                {
                  "title": "수정 제목"
                }
                """;

        ResponseEntity<String> buyerCreate = postEvent(createBody, buyerToken);
        assertThat(buyerCreate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(buyerCreate.getBody()).path("code").asText())
                .isEqualTo("AUTH_ACCESS_DENIED");

        ResponseEntity<String> buyerPatch = patchEvent(event.getId(), patchBody, buyerToken);
        assertThat(buyerPatch.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(buyerPatch.getBody()).path("code").asText())
                .isEqualTo("AUTH_ACCESS_DENIED");

        ResponseEntity<String> unauthCreate = postEvent(createBody, null);
        assertThat(unauthCreate.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(objectMapper.readTree(unauthCreate.getBody()).path("status").asInt())
                .isEqualTo(401);

        ResponseEntity<String> unauthPatch = patchEvent(event.getId(), patchBody, null);
        assertThat(unauthPatch.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(objectMapper.readTree(unauthPatch.getBody()).path("status").asInt())
                .isEqualTo(401);
    }

    @Test
    @DisplayName("행사 등록 시 필수 입력 누락, 공백 문자열, 길이 초과 요청은 400 Bad Request와 필드별 errors를 반환한다")
    void rejectsInvalidCreateEventInput() throws Exception {
        Member organizer = saveOrganizer("org-valid-1", "org-valid-1@tiggle.dev", "주최자");
        String token = issueAccessToken(organizer);
        String longTitle = "가".repeat(201);
        String invalidBody = """
                {
                  "title": "%s",
                  "description": "   ",
                  "venue": "",
                  "category": null
                }
                """.formatted(longTitle);

        ResponseEntity<String> response = postEvent(invalidBody, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("code").asText()).isEqualTo("COMMON_INVALID_INPUT");
        assertThat(json.path("errors")).isNotEmpty();
        assertThat(json.path("errors").size()).isGreaterThanOrEqualTo(4);
    }

    @Test
    @DisplayName("행사 수정 시 빈 본문, 공백 문자열, 길이 초과 요청은 400 Bad Request로 거절한다")
    void rejectsInvalidUpdateEventInput() throws Exception {
        Member organizer = saveOrganizer("org-valid-2", "org-valid-2@tiggle.dev", "주최자");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        ResponseEntity<String> emptyResponse = patchEvent(event.getId(), "{}", token);
        assertThat(emptyResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(emptyResponse.getBody()).path("code").asText())
                .isEqualTo("ORG_INVALID_EVENT_INPUT");

        ResponseEntity<String> blankResponse = patchEvent(event.getId(), "{\"title\":\"   \"}", token);
        assertThat(blankResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode blankJson = objectMapper.readTree(blankResponse.getBody());
        assertThat(blankJson.path("code").asText()).isEqualTo("COMMON_INVALID_INPUT");
        assertThat(blankJson.path("errors")).isNotEmpty();

        String longVenue = "나".repeat(201);
        ResponseEntity<String> tooLongResponse = patchEvent(event.getId(), "{\"venue\":\"" + longVenue + "\"}", token);
        assertThat(tooLongResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(tooLongResponse.getBody()).path("code").asText())
                .isEqualTo("COMMON_INVALID_INPUT");
    }

    @Test
    @DisplayName("소유 주최자가 회차가 없거나 SCHEDULED 회차만 있는 행사를 부분 수정하면 전달된 필드만 갱신되고 나머지는 유지된다")
    void updatesEventPartiallyWhenNoOpenedOrClosedSchedule() throws Exception {
        Member organizer = saveOrganizer("org-patch-1", "org-patch-1@tiggle.dev", "주최자");
        String token = issueAccessToken(organizer);
        Event event = saveEvent(organizer.getId());
        eventScheduleRepository.save(createScheduledSchedule(event.getId()));

        String patchBody = """
                {
                  "title": "수정된 콘서트",
                  "category": "MUSICAL"
                }
                """;

        ResponseEntity<String> response = patchEvent(event.getId(), patchBody, token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("id").asLong()).isEqualTo(event.getId());
        assertThat(json.path("title").asText()).isEqualTo("수정된 콘서트");
        assertThat(json.path("description").asText()).isEqualTo("원래 설명입니다.");
        assertThat(json.path("venue").asText()).isEqualTo("원래 공연장");
        assertThat(json.path("category").asText()).isEqualTo("MUSICAL");
    }

    @Test
    @DisplayName("다른 ORGANIZER가 타인의 행사를 수정하려 하면 403 Forbidden으로 거절한다")
    void rejectsUpdateByAnotherOrganizer() throws Exception {
        Member owner = saveOrganizer("org-owner-1", "org-owner-1@tiggle.dev", "소유자");
        Member other = saveOrganizer("org-other-1", "org-other-1@tiggle.dev", "타주최자");
        Event event = saveEvent(owner.getId());
        String otherToken = issueAccessToken(other);

        ResponseEntity<String> response = patchEvent(event.getId(), "{\"title\":\"탈취 시도\"}", otherToken);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_FORBIDDEN");
    }

    @Test
    @DisplayName("OPEN 또는 CLOSED 상태의 회차가 존재하는 행사는 소유 주최자라도 수정 시 409 Conflict로 거절한다")
    void rejectsUpdateWhenOpenedOrClosedScheduleExists() throws Exception {
        Member organizer = saveOrganizer("org-conflict-1", "org-conflict-1@tiggle.dev", "주최자");
        String token = issueAccessToken(organizer);

        Event eventWithOpen = saveEvent(organizer.getId());
        EventSchedule openSchedule = createScheduledSchedule(eventWithOpen.getId());
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        ResponseEntity<String> openResponse = patchEvent(eventWithOpen.getId(), "{\"title\":\"수정 불가\"}", token);
        assertThat(openResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(openResponse.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_NOT_MODIFIABLE");

        Event eventWithClosed = saveEvent(organizer.getId());
        EventSchedule closedSchedule = createScheduledSchedule(eventWithClosed.getId());
        closedSchedule.close();
        eventScheduleRepository.save(closedSchedule);

        ResponseEntity<String> closedResponse = patchEvent(eventWithClosed.getId(), "{\"title\":\"수정 불가\"}", token);
        assertThat(closedResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(closedResponse.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_NOT_MODIFIABLE");
    }

    @Test
    @DisplayName("DB 상태가 SCHEDULED라도 예매 오픈 시각이 도래한 회차가 있으면 행사 수정을 409 Conflict로 거절한다")
    void rejectsUpdateWhenScheduleSalesOpenAtReachedEvenIfStatusIsScheduled() throws Exception {
        Member organizer = saveOrganizer("org-conflict-due", "org-conflict-due@tiggle.dev", "주최자정각");
        String token = issueAccessToken(organizer);
        Event event = saveEvent(organizer.getId());

        Instant pastBase = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(120);
        EventSchedule dueSchedule = EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(pastBase.plusSeconds(10800))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(pastBase.plusSeconds(7200))
                .now(pastBase)
                .build();
        eventScheduleRepository.save(dueSchedule);

        ResponseEntity<String> response = patchEvent(event.getId(), "{\"title\":\"정각 후 수정 시도\"}", token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_NOT_MODIFIABLE");
    }

    @Test
    @DisplayName("존재하지 않는 eventId 수정 요청 시 404 Not Found를 반환한다")
    void returnsNotFoundWhenEventDoesNotExist() throws Exception {
        Member organizer = saveOrganizer("org-notfound-1", "org-notfound-1@tiggle.dev", "주최자");
        String token = issueAccessToken(organizer);

        ResponseEntity<String> response = patchEvent(999_999L, "{\"title\":\"없는 행사\"}", token);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("ORG_EVENT_NOT_FOUND");
    }

    @Test
    @DisplayName("동시 수정으로 오래된 버전의 행사를 갱신하면 @Version 낙관적 락 충돌이 발생한다")
    void blocksStaleUpdateWithOptimisticLock() {
        Member organizer = saveOrganizer("org-lock-1", "org-lock-1@tiggle.dev", "주최자");
        Event saved = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outerTx.executeWithoutResult(status -> {
                    Event staleEvent = eventRepository.findById(saved.getId()).orElseThrow();

                    ResponseEntity<String> concurrentUpdate = patchEvent(saved.getId(), "{\"title\":\"선행 수정\"}", token);
                    assertThat(concurrentUpdate.getStatusCode()).isEqualTo(HttpStatus.OK);

                    staleEvent.update(
                            organizer.getId(),
                            EventUpdateSpec.builder()
                                    .title("지연 수정")
                                    .description(staleEvent.getDescription())
                                    .venue(staleEvent.getVenue())
                                    .category(staleEvent.getCategory())
                                    .build(),
                            false);
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Event reloaded = eventRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getTitle()).isEqualTo("선행 수정");
        assertThat(reloaded.getVersion()).isGreaterThan(saved.getVersion());
    }

    @Test
    @DisplayName("행사 수정 도중 스케줄러가 회차를 OPEN으로 먼저 커밋하면 같은 Event의 @Version 충돌로 수정이 롤백된다")
    void rejectsEventUpdateWhenScheduleOpensConcurrentlyDuringUpdateTransaction() {
        Member organizer = saveOrganizer("org-toctou-1", "org-toctou-1@tiggle.dev", "주최자");
        Event savedEvent = saveEvent(organizer.getId());
        EventSchedule savedSchedule = eventScheduleRepository.save(createScheduledSchedule(savedEvent.getId()));
        Instant openTime = savedSchedule.getSalesOpenAt();

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> outerTx.executeWithoutResult(status -> {
                    organizerEventCommandService.updateEvent(UpdateEventCommand.builder()
                            .organizerId(organizer.getId())
                            .eventId(savedEvent.getId())
                            .title("예매 오픈과 경합한 수정 제목")
                            .build());

                    ScheduleStatusTransitionResult transitionResult =
                            transitionService.transitionDueSchedules(openTime);
                    assertThat(transitionResult).isEqualTo(new ScheduleStatusTransitionResult(1, 0, 0));
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Event reloadedEvent = eventRepository.findById(savedEvent.getId()).orElseThrow();
        EventSchedule reloadedSchedule =
                eventScheduleRepository.findById(savedSchedule.getId()).orElseThrow();
        assertThat(reloadedSchedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);
        assertThat(reloadedEvent.getTitle()).isEqualTo("원래 콘서트");
        assertThat(reloadedEvent.getVersion()).isEqualTo(1L);
    }

    @Test
    @DisplayName("실제 HTTP 행사 수정 요청이 낙관적 락 충돌을 만나면 GlobalExceptionHandler가 409 COMMON_CONFLICT ProblemDetail을 반환한다")
    void returnsHttp409CommonConflictWhenOptimisticLockFails() throws Exception {
        Member organizer = saveOrganizer("org-http-409-1", "org-http-409-1@tiggle.dev", "주최자");
        Event saved = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<ResponseEntity<String>> patchFuture;
        try {
            // 낙관적 락 경합을 재현하기 위해 선행 트랜잭션이 행 잠금을 유지한 상태에서 HTTP PATCH 요청이 UPDATE 단계까지 진입해 대기하도록 동기화합니다.
            patchFuture = outerTx.execute(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM events WHERE id = ? FOR UPDATE", Long.class, saved.getId());

                Future<ResponseEntity<String>> future =
                        executor.submit(() -> patchEvent(saved.getId(), "{\"title\":\"경합 HTTP 수정\"}", token));

                awaitTransactionLockWait();
                jdbcTemplate.update(
                        "UPDATE events SET title = ?, version = version + 1 WHERE id = ?", "선행 커밋 수정", saved.getId());
                return future;
            });

            ResponseEntity<String> response = patchFuture.get(10, TimeUnit.SECONDS);

            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(response.getHeaders().getContentType()).isNotNull();
            assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .isTrue();

            JsonNode json = objectMapper.readTree(response.getBody());
            assertThat(json.path("status").asInt()).isEqualTo(409);
            assertThat(json.path("code").asText()).isEqualTo("COMMON_CONFLICT");

            Event reloaded = eventRepository.findById(saved.getId()).orElseThrow();
            assertThat(reloaded.getTitle()).isEqualTo("선행 커밋 수정");
            assertThat(reloaded.getVersion()).isEqualTo(1L);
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
                .title("원래 콘서트")
                .description("원래 설명입니다.")
                .venue("원래 공연장")
                .category(EventCategory.CONCERT)
                .build());
    }

    private EventSchedule createScheduledSchedule(Long eventId) {
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        return EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(base.plusSeconds(10800))
                .salesOpenAt(base.plusSeconds(3600))
                .salesCloseAt(base.plusSeconds(7200))
                .now(base)
                .build();
    }

    private String issueAccessToken(Member member) {
        return authTokenService.issueTokens(member.getId()).accessToken().token();
    }

    private ResponseEntity<String> postEvent(String jsonBody, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(
                ORGANIZER_EVENTS_PATH, HttpMethod.POST, new HttpEntity<>(jsonBody, headers), String.class);
    }

    private ResponseEntity<String> patchEvent(Long eventId, String jsonBody, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(
                ORGANIZER_EVENTS_PATH + "/" + eventId,
                HttpMethod.PATCH,
                new HttpEntity<>(jsonBody, headers),
                String.class);
    }
}
