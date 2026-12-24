package com.tiggle.core.organizer.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.LocalStackTestcontainersConfiguration;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventImage;
import com.tiggle.core.organizer.domain.EventImageRepository;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import com.tiggle.core.organizer.infrastructure.S3Properties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, LocalStackTestcontainersConfiguration.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrganizerEventImageIntegrationTest {

    private final HttpClient httpClient = HttpClient.newHttpClient();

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
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private S3Client s3Client;

    @Autowired
    private S3Properties s3Properties;

    @BeforeEach
    void setUp() {
        eventImageRepository.deleteAllInBatch();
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
    @DisplayName("Presigned URL 발급 후 LocalStack에 실제 PUT 업로드하고 완료 등록하면 공개 행사 상세에 이미지 URL이 노출된다")
    void fullEndToEndUploadAndExposeInPublicEventDetail() throws Exception {
        Member organizer = saveOrganizer("org-img-1", "org-img-1@tiggle.dev", "주최자1");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);
        byte[] payload = "localstack-end-to-end-png-image".getBytes(StandardCharsets.UTF_8);

        ResponseEntity<String> presignResponse = postPresignedUrl(event.getId(), "image/png", payload.length, token);

        assertThat(presignResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode presignJson = objectMapper.readTree(presignResponse.getBody());
        String uploadUrl = presignJson.path("uploadUrl").asText();
        String objectKey = presignJson.path("objectKey").asText();
        assertThat(uploadUrl).isNotBlank();
        assertThat(objectKey).startsWith("events/" + event.getId() + "/").endsWith(".png");
        assertThat(Instant.parse(presignJson.path("expiresAt").asText())).isAfter(Instant.now());
        assertThat(presignJson.path("requiredHeaders").path("Content-Type").asText())
                .isEqualTo("image/png");

        HttpResponse<String> putResponse = uploadToPresignedUrl(uploadUrl, "image/png", payload);
        assertThat(putResponse.statusCode()).isEqualTo(200);

        ResponseEntity<String> registerResponse = postRegisterImage(event.getId(), objectKey, token);

        assertThat(registerResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registerResponse.getHeaders().getLocation()).hasToString("/api/v1/events/" + event.getId());
        JsonNode registerJson = objectMapper.readTree(registerResponse.getBody());
        long imageId = registerJson.path("id").asLong();
        String imageUrl = registerJson.path("url").asText();
        assertThat(imageId).isPositive();
        assertThat(registerJson.path("eventId").asLong()).isEqualTo(event.getId());
        assertThat(registerJson.path("objectKey").asText()).isEqualTo(objectKey);
        assertThat(imageUrl).endsWith("/" + objectKey);
        assertThat(registerJson.path("contentType").asText()).isEqualTo("image/png");
        assertThat(registerJson.path("fileSize").asLong()).isEqualTo(payload.length);
        assertThat(registerJson.path("createdAt").asText()).isNotBlank();

        ResponseEntity<String> detailResponse =
                restTemplate.getForEntity("/api/v1/events/" + event.getId(), String.class);
        assertThat(detailResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detailJson = objectMapper.readTree(detailResponse.getBody());
        assertThat(detailJson.path("images")).hasSize(1);
        assertThat(detailJson.path("images").get(0).path("id").asLong()).isEqualTo(imageId);
        assertThat(detailJson.path("images").get(0).path("url").asText()).isEqualTo(imageUrl);
    }

    @Test
    @DisplayName("OPEN 회차와 CLOSED 회차만 존재하는 행사에서도 5장 제한 이내에서 이미지 업로드와 완료 등록이 정상 동작한다")
    void allowsImageUploadWhenEventHasOpenOrClosedSchedule() throws Exception {
        Member organizer = saveOrganizer("org-img-2", "org-img-2@tiggle.dev", "주최자2");
        Event openEvent = saveEvent(organizer.getId());
        Event closedEvent = saveEvent(organizer.getId());
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        EventSchedule openSchedule = EventSchedule.builder()
                .eventId(openEvent.getId())
                .performanceAt(base.plusSeconds(7200))
                .salesOpenAt(base.plusSeconds(3600))
                .salesCloseAt(base.plusSeconds(5400))
                .now(base)
                .build();
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        EventSchedule closedSchedule = EventSchedule.builder()
                .eventId(closedEvent.getId())
                .performanceAt(base.plusSeconds(7200))
                .salesOpenAt(base.plusSeconds(3600))
                .salesCloseAt(base.plusSeconds(5400))
                .now(base)
                .build();
        closedSchedule.close();
        eventScheduleRepository.save(closedSchedule);

        String token = issueAccessToken(organizer);

        String openObjectKey = uploadImageAndReturnKey(
                openEvent.getId(), "image/jpeg", "open-event-poster-jpeg".getBytes(StandardCharsets.UTF_8), token);
        ResponseEntity<String> openRegisterResponse = postRegisterImage(openEvent.getId(), openObjectKey, token);
        assertThat(openRegisterResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(eventImageRepository.countByEventId(openEvent.getId())).isEqualTo(1L);

        String closedObjectKey = uploadImageAndReturnKey(
                closedEvent.getId(), "image/png", "closed-event-poster-png".getBytes(StandardCharsets.UTF_8), token);
        ResponseEntity<String> closedRegisterResponse = postRegisterImage(closedEvent.getId(), closedObjectKey, token);
        assertThat(closedRegisterResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(eventImageRepository.countByEventId(closedEvent.getId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("허용 외 타입, 5MB 초과, 5장째 성공 후 6장째 요청은 각각 400 또는 409로 거절한다")
    void rejectsInvalidTypeOversizedAndSixthImage() throws Exception {
        Member organizer = saveOrganizer("org-img-3", "org-img-3@tiggle.dev", "주최자3");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        ResponseEntity<String> invalidTypeResponse = postPresignedUrl(event.getId(), "image/gif", 1024L, token);
        assertProblemDetail(invalidTypeResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_TYPE");

        ResponseEntity<String> oversizedResponse =
                postPresignedUrl(event.getId(), "image/png", EventImage.MAX_FILE_SIZE_BYTES + 1, token);
        assertProblemDetail(oversizedResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_SIZE");

        for (int i = 0; i < EventImage.MAX_IMAGES_PER_EVENT; i++) {
            byte[] payload = ("image-body-" + i).getBytes(StandardCharsets.UTF_8);
            String objectKey = uploadImageAndReturnKey(event.getId(), "image/webp", payload, token);
            ResponseEntity<String> registered = postRegisterImage(event.getId(), objectKey, token);
            assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        ResponseEntity<String> sixthPresignResponse = postPresignedUrl(event.getId(), "image/webp", 512L, token);
        assertProblemDetail(sixthPresignResponse, HttpStatus.CONFLICT, "ORG_EVENT_IMAGE_LIMIT_EXCEEDED");

        String extraKey = EventImage.generateObjectKey(event.getId(), "image/webp");
        ResponseEntity<String> sixthRegisterResponse = postRegisterImage(event.getId(), extraKey, token);
        assertProblemDetail(sixthRegisterResponse, HttpStatus.CONFLICT, "ORG_EVENT_IMAGE_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("이미지 요청 DTO가 빈 본문이거나 공백 입력이면 @Valid 검증으로 400 COMMON_INVALID_INPUT과 errors 필드를 반환한다")
    void rejectsBlankAndEmptyImageRequestBodiesWithValidationErrors() throws Exception {
        Member organizer = saveOrganizer("org-img-valid", "org-img-valid@tiggle.dev", "주최자검증");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        ResponseEntity<String> emptyPresignResponse = restTemplate.exchange(
                "/api/v1/organizer/events/" + event.getId() + "/images/presigned-url",
                HttpMethod.POST,
                jsonEntity("{}", token),
                String.class);
        assertProblemDetail(emptyPresignResponse, HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        JsonNode emptyPresignJson = objectMapper.readTree(emptyPresignResponse.getBody());
        assertThat(emptyPresignJson.path("errors").findValuesAsText("field")).contains("contentType", "fileSize");

        ResponseEntity<String> blankPresignResponse = restTemplate.exchange(
                "/api/v1/organizer/events/" + event.getId() + "/images/presigned-url",
                HttpMethod.POST,
                jsonEntity("{\"contentType\": \"   \", \"fileSize\": 1024}", token),
                String.class);
        assertProblemDetail(blankPresignResponse, HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        JsonNode blankPresignJson = objectMapper.readTree(blankPresignResponse.getBody());
        assertThat(blankPresignJson.path("errors").findValuesAsText("field")).contains("contentType");

        ResponseEntity<String> emptyRegisterResponse = restTemplate.exchange(
                "/api/v1/organizer/events/" + event.getId() + "/images",
                HttpMethod.POST,
                jsonEntity("{}", token),
                String.class);
        assertProblemDetail(emptyRegisterResponse, HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        JsonNode emptyRegisterJson = objectMapper.readTree(emptyRegisterResponse.getBody());
        assertThat(emptyRegisterJson.path("errors").findValuesAsText("field")).contains("objectKey");

        ResponseEntity<String> blankRegisterResponse = restTemplate.exchange(
                "/api/v1/organizer/events/" + event.getId() + "/images",
                HttpMethod.POST,
                jsonEntity("{\"objectKey\": \"   \"}", token),
                String.class);
        assertProblemDetail(blankRegisterResponse, HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        JsonNode blankRegisterJson = objectMapper.readTree(blankRegisterResponse.getBody());
        assertThat(blankRegisterJson.path("errors").findValuesAsText("field")).contains("objectKey");
    }

    @Test
    @DisplayName("미업로드 키(400), 타 행사 프리픽스(400), 중복 키(409) 완료 등록을 거절한다")
    void rejectsMissingObjectWrongPrefixAndDuplicateKey() throws Exception {
        Member organizer = saveOrganizer("org-img-4", "org-img-4@tiggle.dev", "주최자4");
        Event event = saveEvent(organizer.getId());
        Event otherEvent = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        String notUploadedKey = EventImage.generateObjectKey(event.getId(), "image/png");
        ResponseEntity<String> notUploadedResponse = postRegisterImage(event.getId(), notUploadedKey, token);
        assertThat(notUploadedResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(notUploadedResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_IMAGE_NOT_UPLOADED");

        String otherEventKey = EventImage.generateObjectKey(otherEvent.getId(), "image/png");
        ResponseEntity<String> wrongPrefixResponse = postRegisterImage(event.getId(), otherEventKey, token);
        assertThat(wrongPrefixResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper
                        .readTree(wrongPrefixResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("ORG_INVALID_IMAGE_KEY");

        byte[] payload = "duplicate-check-payload".getBytes(StandardCharsets.UTF_8);
        String uploadedKey = uploadImageAndReturnKey(event.getId(), "image/png", payload, token);
        assertThat(postRegisterImage(event.getId(), uploadedKey, token).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> duplicateResponse = postRegisterImage(event.getId(), uploadedKey, token);
        assertProblemDetail(duplicateResponse, HttpStatus.CONFLICT, "ORG_DUPLICATE_IMAGE_KEY");
    }

    @Test
    @DisplayName("경로 순회나 비허용 확장자 키로 완료 등록을 호출하면 400 ORG_INVALID_IMAGE_KEY ProblemDetail을 반환한다")
    void rejectsPathTraversalAndDisallowedExtensionKeys() throws Exception {
        Member organizer = saveOrganizer("org-img-4b", "org-img-4b@tiggle.dev", "주최자4b");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        String pathTraversalKey = "events/" + event.getId() + "/../999/550e8400-e29b-41d4-a716-446655440000.png";
        ResponseEntity<String> traversalResponse = postRegisterImage(event.getId(), pathTraversalKey, token);
        assertProblemDetail(traversalResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_KEY");

        String disallowedExtensionKey = "events/" + event.getId() + "/550e8400-e29b-41d4-a716-446655440000.html";
        ResponseEntity<String> disallowedExtensionResponse =
                postRegisterImage(event.getId(), disallowedExtensionKey, token);
        assertProblemDetail(disallowedExtensionResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_KEY");
    }

    @Test
    @DisplayName("LocalStack에 허용 외 Content-Type이나 5MB 초과 파일이 직접 업로드되면 HeadObject 교차 검증에서 400으로 거절한다")
    void rejectsTamperedS3ObjectOnHeadObjectCrossValidation() throws Exception {
        Member organizer = saveOrganizer("org-img-4c", "org-img-4c@tiggle.dev", "주최자4c");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        String tamperedTypeKey = EventImage.generateObjectKey(event.getId(), "image/png");
        putObjectDirectly(tamperedTypeKey, "application/pdf", "not-an-image".getBytes(StandardCharsets.UTF_8));
        ResponseEntity<String> invalidTypeResponse = postRegisterImage(event.getId(), tamperedTypeKey, token);
        assertProblemDetail(invalidTypeResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_TYPE");

        String oversizedKey = EventImage.generateObjectKey(event.getId(), "image/png");
        byte[] oversizedPayload = new byte[(int) (EventImage.MAX_FILE_SIZE_BYTES + 1)];
        putObjectDirectly(oversizedKey, "image/png", oversizedPayload);
        ResponseEntity<String> oversizedResponse = postRegisterImage(event.getId(), oversizedKey, token);
        assertProblemDetail(oversizedResponse, HttpStatus.BAD_REQUEST, "ORG_INVALID_IMAGE_SIZE");
    }

    @Test
    @DisplayName("타 주최자는 403, BUYER는 403, 비인증 사용자는 401, 존재하지 않는 행사는 404 ProblemDetail과 에러 코드를 반환한다")
    void enforcesAuthorizationAndNotFound() throws Exception {
        Member owner = saveOrganizer("org-img-5a", "org-img-5a@tiggle.dev", "소유자");
        Member otherOrganizer = saveOrganizer("org-img-5b", "org-img-5b@tiggle.dev", "타주최자");
        Member buyer = saveBuyer("buyer-img-5", "buyer-img-5@tiggle.dev", "구매자");
        Event event = saveEvent(owner.getId());

        String ownerToken = issueAccessToken(owner);
        String otherOrganizerToken = issueAccessToken(otherOrganizer);
        String buyerToken = issueAccessToken(buyer);
        String objectKey = EventImage.generateObjectKey(event.getId(), "image/png");

        assertProblemDetail(
                postPresignedUrl(event.getId(), "image/png", 1024L, otherOrganizerToken),
                HttpStatus.FORBIDDEN,
                "ORG_EVENT_FORBIDDEN");
        assertProblemDetail(
                postRegisterImage(event.getId(), objectKey, otherOrganizerToken),
                HttpStatus.FORBIDDEN,
                "ORG_EVENT_FORBIDDEN");

        assertProblemDetail(
                postPresignedUrl(event.getId(), "image/png", 1024L, buyerToken),
                HttpStatus.FORBIDDEN,
                "AUTH_ACCESS_DENIED");
        assertProblemDetail(
                postRegisterImage(event.getId(), objectKey, buyerToken), HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED");

        assertProblemDetail(
                postPresignedUrl(event.getId(), "image/png", 1024L, null),
                HttpStatus.UNAUTHORIZED,
                "AUTH_AUTHENTICATION_REQUIRED");
        assertProblemDetail(
                postRegisterImage(event.getId(), objectKey, null),
                HttpStatus.UNAUTHORIZED,
                "AUTH_AUTHENTICATION_REQUIRED");

        assertProblemDetail(
                postPresignedUrl(999_999L, "image/png", 1024L, ownerToken),
                HttpStatus.NOT_FOUND,
                "ORG_EVENT_NOT_FOUND");
        assertProblemDetail(
                postRegisterImage(999_999L, EventImage.generateObjectKey(999_999L, "image/png"), ownerToken),
                HttpStatus.NOT_FOUND,
                "ORG_EVENT_NOT_FOUND");
    }

    @Test
    @DisplayName("4장이 등록된 행사에 5번째 이미지 등록 요청이 동시에 들어오면 1건만 성공하고 나머지는 409로 거절되어 5장을 초과하지 않는다")
    void enforcesFiveImageLimitUnderConcurrentRegistrations() throws Exception {
        Member organizer = saveOrganizer("org-img-6", "org-img-6@tiggle.dev", "주최자6");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);

        for (int i = 0; i < 4; i++) {
            String key = uploadImageAndReturnKey(
                    event.getId(), "image/png", ("seed-image-" + i).getBytes(StandardCharsets.UTF_8), token);
            assertThat(postRegisterImage(event.getId(), key, token).getStatusCode())
                    .isEqualTo(HttpStatus.CREATED);
        }

        String concurrentKey1 = uploadImageAndReturnKey(
                event.getId(), "image/png", "concurrent-image-1".getBytes(StandardCharsets.UTF_8), token);
        String concurrentKey2 = uploadImageAndReturnKey(
                event.getId(), "image/png", "concurrent-image-2".getBytes(StandardCharsets.UTF_8), token);

        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> future1 = executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return postRegisterImage(event.getId(), concurrentKey1, token);
            });
            Future<ResponseEntity<String>> future2 = executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return postRegisterImage(event.getId(), concurrentKey2, token);
            });

            readyLatch.await();
            startLatch.countDown();

            List<ResponseEntity<String>> responses = List.of(future1.get(), future2.get());
            List<HttpStatus> statuses = responses.stream()
                    .map(response -> HttpStatus.valueOf(response.getStatusCode().value()))
                    .toList();

            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
            ResponseEntity<String> conflictResponse = responses.stream()
                    .filter(response -> response.getStatusCode().value() == HttpStatus.CONFLICT.value())
                    .findFirst()
                    .orElseThrow();
            assertThat(conflictResponse.getHeaders().getContentType()).isNotNull();
            assertThat(conflictResponse
                            .getHeaders()
                            .getContentType()
                            .isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .isTrue();
            assertThat(objectMapper
                            .readTree(conflictResponse.getBody())
                            .path("code")
                            .asText())
                    .isIn("ORG_EVENT_IMAGE_LIMIT_EXCEEDED", "COMMON_CONFLICT");
            assertThat(eventImageRepository.countByEventId(event.getId())).isEqualTo(5L);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("이미지 완료 등록 트랜잭션이 Event 버전을 강제 증가시켜 동시 커밋 시 낙관적 락 충돌을 발생시킨다")
    void detectsOptimisticLockConflictWhenEventVersionChangesConcurrently() throws Exception {
        Member organizer = saveOrganizer("org-img-7", "org-img-7@tiggle.dev", "주최자7");
        Event event = saveEvent(organizer.getId());
        String token = issueAccessToken(organizer);
        String uploadedKey = uploadImageAndReturnKey(
                event.getId(), "image/png", "optimistic-lock-image".getBytes(StandardCharsets.UTF_8), token);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
                    Event lockedEvent = eventRepository
                            .findByIdWithOptimisticForceIncrement(event.getId())
                            .orElseThrow();
                    assertThat(lockedEvent.getId()).isEqualTo(event.getId());

                    // 별도 HTTP 요청 트랜잭션에서 완료 등록을 먼저 커밋해 Event 버전을 증가시킵니다.
                    ResponseEntity<String> response = postRegisterImage(event.getId(), uploadedKey, token);
                    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    private void putObjectDirectly(String objectKey, String contentType, byte[] payload) {
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(s3Properties.bucket())
                        .key(objectKey)
                        .contentType(contentType)
                        .build(),
                RequestBody.fromBytes(payload));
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

    private String uploadImageAndReturnKey(Long eventId, String contentType, byte[] payload, String token)
            throws Exception {
        ResponseEntity<String> presignResponse = postPresignedUrl(eventId, contentType, payload.length, token);
        assertThat(presignResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode presignJson = objectMapper.readTree(presignResponse.getBody());
        String uploadUrl = presignJson.path("uploadUrl").asText();
        String objectKey = presignJson.path("objectKey").asText();

        HttpResponse<String> putResponse = uploadToPresignedUrl(uploadUrl, contentType, payload);
        assertThat(putResponse.statusCode()).isEqualTo(200);
        return objectKey;
    }

    private HttpResponse<String> uploadToPresignedUrl(String uploadUrl, String contentType, byte[] payload)
            throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(uploadUrl))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(payload))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private ResponseEntity<String> postPresignedUrl(Long eventId, String contentType, long fileSize, String token) {
        String body = """
                {
                  "contentType": "%s",
                  "fileSize": %d
                }
                """.formatted(contentType, fileSize);
        return restTemplate.exchange(
                "/api/v1/organizer/events/" + eventId + "/images/presigned-url",
                HttpMethod.POST,
                jsonEntity(body, token),
                String.class);
    }

    private ResponseEntity<String> postRegisterImage(Long eventId, String objectKey, String token) {
        String body = """
                {
                  "objectKey": "%s"
                }
                """.formatted(objectKey);
        return restTemplate.exchange(
                "/api/v1/organizer/events/" + eventId + "/images",
                HttpMethod.POST,
                jsonEntity(body, token),
                String.class);
    }

    private HttpEntity<String> jsonEntity(String body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return new HttpEntity<>(body, headers);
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
                .description("행사 설명")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build());
    }

    private String issueAccessToken(Member member) {
        return authTokenService.issueTokens(member.getId()).accessToken().token();
    }
}
