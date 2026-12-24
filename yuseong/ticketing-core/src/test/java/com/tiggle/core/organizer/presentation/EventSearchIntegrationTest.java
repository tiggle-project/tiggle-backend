package com.tiggle.core.organizer.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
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
import java.time.Instant;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EventSearchIntegrationTest {

    private static final String PUBLIC_EVENTS_PATH = "/api/v1/events";
    private static final Instant BASE_NOW = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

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
    private EventImageRepository eventImageRepository;

    private Member organizer;

    @BeforeEach
    void setUp() {
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventImageRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
        memberRepository.deleteAll();

        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("org-search-1")
                .email("org-search-1@tiggle.dev")
                .name("검색주최자")
                .build();
        member.grantOrganizer();
        organizer = memberRepository.save(member);
    }

    @Test
    @DisplayName("비인증 포함 누구나 조건 없이 행사 목록을 조회하면 전체 행사가 대표 썸네일과 가장 빠른 공연 일시와 함께 PageResponse로 반환된다")
    void searchesAllEventsWithoutConditions() throws Exception {
        Event first = saveEvent("첫 번째 콘서트", EventCategory.CONCERT);
        Event second = saveEvent("두 번째 전시", EventCategory.EXHIBITION);

        String firstObjectKey = EventImage.generateObjectKey(first.getId(), "image/jpeg");
        String secondObjectKey = EventImage.generateObjectKey(first.getId(), "image/jpeg");
        saveImage(first.getId(), firstObjectKey, 0L);
        saveImage(first.getId(), secondObjectKey, 1L);

        Instant earlyPerf = Instant.parse("2026-12-10T10:00:00Z");
        Instant latePerf = Instant.parse("2026-12-20T10:00:00Z");
        saveSchedule(first.getId(), latePerf);
        saveSchedule(first.getId(), earlyPerf);

        ResponseEntity<String> response = restTemplate.getForEntity(PUBLIC_EVENTS_PATH, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("page").asInt()).isZero();
        assertThat(json.path("size").asInt()).isEqualTo(20);
        assertThat(json.path("totalElements").asLong()).isEqualTo(2L);
        assertThat(json.path("totalPages").asInt()).isEqualTo(1);
        assertThat(json.path("hasNext").asBoolean()).isFalse();

        JsonNode items = json.path("items");
        assertThat(items).hasSize(2);

        // 기본 정렬(createdAt DESC, id DESC)에 따라 나중에 저장된 행사부터 반환한다.
        JsonNode latestItem = items.get(0);
        assertThat(latestItem.path("id").asLong()).isEqualTo(second.getId());
        assertThat(latestItem.path("thumbnailUrl").isNull()).isTrue();
        assertThat(latestItem.path("earliestPerformanceAt").isNull()).isTrue();

        JsonNode firstItem = items.get(1);
        assertThat(firstItem.path("id").asLong()).isEqualTo(first.getId());
        assertThat(firstItem.path("thumbnailUrl").asText()).isEqualTo("https://cdn.tiggle.test/" + firstObjectKey);
        assertThat(firstItem.path("earliestPerformanceAt").asText()).isEqualTo(earlyPerf.toString());
    }

    @Test
    @DisplayName("카테고리 단일 조건으로 조회하면 해당 카테고리의 행사만 반환된다")
    void filtersByCategory() throws Exception {
        Event concert = saveEvent("락 콘서트", EventCategory.CONCERT);
        saveEvent("클래식 뮤지컬", EventCategory.MUSICAL);

        ResponseEntity<String> response =
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?category=CONCERT", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("totalElements").asLong()).isEqualTo(1L);
        assertThat(extractIds(json)).containsExactly(concert.getId());
    }

    @Test
    @DisplayName("기간(from과 to 동시, from만, to만) 조건으로 조회하면 양 끝 포함 범위의 회차를 가진 행사만 반환된다")
    void filtersByClosedAndHalfOpenPerformanceDateRanges() throws Exception {
        Event dec10 = saveEvent("12월 10일 공연", EventCategory.CONCERT);
        Event dec20 = saveEvent("12월 20일 공연", EventCategory.CONCERT);
        Event dec30 = saveEvent("12월 30일 공연", EventCategory.CONCERT);
        saveEvent("회차 없는 행사", EventCategory.CONCERT);

        saveSchedule(dec10.getId(), Instant.parse("2026-12-10T10:00:00Z"));
        saveSchedule(dec20.getId(), Instant.parse("2026-12-20T10:00:00Z"));
        saveSchedule(dec30.getId(), Instant.parse("2026-12-30T10:00:00Z"));

        // from과 to가 모두 주어지면 양 끝 경계 시각을 포함한 회차를 가진 행사만 반환한다.
        ResponseEntity<String> closedRange = restTemplate.getForEntity(
                PUBLIC_EVENTS_PATH + "?from=2026-12-10T10:00:00Z&to=2026-12-20T10:00:00Z&sort=id,asc", String.class);
        assertThat(closedRange.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode closedJson = objectMapper.readTree(closedRange.getBody());
        assertThat(closedJson.path("totalElements").asLong()).isEqualTo(2L);
        assertThat(extractIds(closedJson)).containsExactly(dec10.getId(), dec20.getId());

        // from만 주어지면 시작 시각 이상의 회차를 가진 행사를 모두 반환한다.
        ResponseEntity<String> fromOnly =
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?from=2026-12-20T10:00:00Z&sort=id,asc", String.class);
        assertThat(fromOnly.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode fromJson = objectMapper.readTree(fromOnly.getBody());
        assertThat(fromJson.path("totalElements").asLong()).isEqualTo(2L);
        assertThat(extractIds(fromJson)).containsExactly(dec20.getId(), dec30.getId());

        // to만 주어지면 종료 시각 이하의 회차를 가진 행사를 모두 반환한다.
        ResponseEntity<String> toOnly =
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?to=2026-12-10T10:00:00Z&sort=id,asc", String.class);
        assertThat(toOnly.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode toJson = objectMapper.readTree(toOnly.getBody());
        assertThat(toJson.path("totalElements").asLong()).isEqualTo(1L);
        assertThat(extractIds(toJson)).containsExactly(dec10.getId());
    }

    @Test
    @DisplayName("판매 상태(SCHEDULED, OPEN, CLOSED) 조건으로 조회하면 해당 상태의 회차를 가진 행사만 반환된다")
    void filtersByScheduleStatus() throws Exception {
        Event scheduledEvent = saveEvent("오픈 대기 행사", EventCategory.FESTIVAL);
        Event openEvent = saveEvent("예매 중 행사", EventCategory.FESTIVAL);
        Event closedEvent = saveEvent("마감 행사", EventCategory.FESTIVAL);

        saveSchedule(scheduledEvent.getId(), Instant.parse("2026-12-15T10:00:00Z"));

        EventSchedule openSchedule = saveSchedule(openEvent.getId(), Instant.parse("2026-12-16T10:00:00Z"));
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        EventSchedule closedSchedule = saveSchedule(closedEvent.getId(), Instant.parse("2026-12-17T10:00:00Z"));
        closedSchedule.close();
        eventScheduleRepository.save(closedSchedule);

        assertThat(extractIds(objectMapper.readTree(restTemplate
                        .getForEntity(PUBLIC_EVENTS_PATH + "?status=SCHEDULED", String.class)
                        .getBody())))
                .containsExactly(scheduledEvent.getId());
        assertThat(extractIds(objectMapper.readTree(restTemplate
                        .getForEntity(PUBLIC_EVENTS_PATH + "?status=OPEN", String.class)
                        .getBody())))
                .containsExactly(openEvent.getId());
        assertThat(extractIds(objectMapper.readTree(restTemplate
                        .getForEntity(PUBLIC_EVENTS_PATH + "?status=CLOSED", String.class)
                        .getBody())))
                .containsExactly(closedEvent.getId());
    }

    @Test
    @DisplayName("한 행사에 조건을 만족하는 회차가 여러 개 있어도 목록과 totalElements에서 중복 집계되지 않는다")
    void doesNotDuplicateEventWhenMultipleSchedulesMatch() throws Exception {
        Event multiScheduleEvent = saveEvent("다회차 콘서트", EventCategory.CONCERT);

        EventSchedule s1 = saveSchedule(multiScheduleEvent.getId(), Instant.parse("2026-12-11T10:00:00Z"));
        EventSchedule s2 = saveSchedule(multiScheduleEvent.getId(), Instant.parse("2026-12-12T10:00:00Z"));
        EventSchedule s3 = saveSchedule(multiScheduleEvent.getId(), Instant.parse("2026-12-13T10:00:00Z"));
        s1.open();
        s2.open();
        s3.open();
        eventScheduleRepository.saveAll(List.of(s1, s2, s3));

        ResponseEntity<String> response = restTemplate.getForEntity(
                PUBLIC_EVENTS_PATH + "?category=CONCERT&from=2026-12-10T00:00:00Z&to=2026-12-15T00:00:00Z&status=OPEN",
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("totalElements").asLong()).isEqualTo(1L);
        assertThat(json.path("items")).hasSize(1);
        assertThat(extractIds(json)).containsExactly(multiScheduleEvent.getId());
    }

    @Test
    @DisplayName("카테고리, 기간, 판매 상태 복합 조건은 동일 회차 기준으로 매칭되며 페이지네이션과 정렬이 정확히 동작한다")
    void filtersByCombinedConditionsOnSameScheduleWithPaginationAndSort() throws Exception {
        Event matchingB = saveEvent("나 콘서트", EventCategory.CONCERT);
        Event matchingA = saveEvent("가 콘서트", EventCategory.CONCERT);
        Event matchingC = saveEvent("다 콘서트", EventCategory.CONCERT);
        Event crossMismatch = saveEvent("교차 불일치 콘서트", EventCategory.CONCERT);
        Event otherCategory = saveEvent("다른 카테고리 뮤지컬", EventCategory.MUSICAL);

        for (Event matching : List.of(matchingB, matchingA, matchingC)) {
            EventSchedule schedule = saveSchedule(matching.getId(), Instant.parse("2026-12-15T10:00:00Z"));
            schedule.open();
            eventScheduleRepository.save(schedule);
        }

        // 기간 조건과 상태 조건을 서로 다른 회차가 각각 만족하는 행사는 제외되어야 한다.
        EventSchedule inRangeClosed = saveSchedule(crossMismatch.getId(), Instant.parse("2026-12-15T10:00:00Z"));
        inRangeClosed.close();
        EventSchedule outRangeOpen = saveSchedule(crossMismatch.getId(), Instant.parse("2026-12-25T10:00:00Z"));
        outRangeOpen.open();
        eventScheduleRepository.saveAll(List.of(inRangeClosed, outRangeOpen));

        EventSchedule musicalOpen = saveSchedule(otherCategory.getId(), Instant.parse("2026-12-15T10:00:00Z"));
        musicalOpen.open();
        eventScheduleRepository.save(musicalOpen);

        String baseQuery = PUBLIC_EVENTS_PATH
                + "?category=CONCERT&from=2026-12-10T00:00:00Z&to=2026-12-20T00:00:00Z&status=OPEN&sort=title,asc";

        ResponseEntity<String> page0Response = restTemplate.getForEntity(baseQuery + "&page=0&size=2", String.class);
        assertThat(page0Response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page0 = objectMapper.readTree(page0Response.getBody());
        assertThat(page0.path("totalElements").asLong()).isEqualTo(3L);
        assertThat(page0.path("totalPages").asInt()).isEqualTo(2);
        assertThat(page0.path("hasNext").asBoolean()).isTrue();
        assertThat(extractIds(page0)).containsExactly(matchingA.getId(), matchingB.getId());

        ResponseEntity<String> page1Response = restTemplate.getForEntity(baseQuery + "&page=1&size=2", String.class);
        assertThat(page1Response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page1 = objectMapper.readTree(page1Response.getBody());
        assertThat(page1.path("totalElements").asLong()).isEqualTo(3L);
        assertThat(page1.path("hasNext").asBoolean()).isFalse();
        assertThat(extractIds(page1)).containsExactly(matchingC.getId());
    }

    @Test
    @DisplayName("페이지 크기가 100을 초과해 요청되면 최대 상한인 100으로 보정되어 응답한다")
    void capsPageSizeAtMaxLimit100() throws Exception {
        saveEvent("상한 테스트 콘서트", EventCategory.CONCERT);

        ResponseEntity<String> response =
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?page=0&size=150", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("size").asInt()).isEqualTo(100);
        assertThat(json.path("totalElements").asLong()).isEqualTo(1L);
    }

    @Test
    @DisplayName("from이 to보다 늦거나 허용되지 않은 sort, 잘못된 페이지네이션 및 형식 오류 파라미터는 400 Bad Request ProblemDetail로 거절한다")
    void rejectsInvalidDateRangeSortAndPaginationParameters() throws Exception {
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(
                        PUBLIC_EVENTS_PATH + "?from=2026-12-20T00:00:00Z&to=2026-12-10T00:00:00Z", String.class),
                "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?sort=venue,asc", String.class),
                "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?sort=createdAt,invalid", String.class),
                "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?page=-1", String.class), "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?size=0", String.class), "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?category=INVALID_CATEGORY", String.class),
                "COMMON_INVALID_INPUT");
        assertBadRequestProblemDetail(
                restTemplate.getForEntity(PUBLIC_EVENTS_PATH + "?from=not-a-timestamp", String.class),
                "COMMON_INVALID_INPUT");
    }

    private void assertBadRequestProblemDetail(ResponseEntity<String> response, String expectedCode) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo(expectedCode);
    }

    private List<Long> extractIds(JsonNode pageJson) {
        return StreamSupport.stream(pageJson.path("items").spliterator(), false)
                .map(node -> node.path("id").asLong())
                .toList();
    }

    private Event saveEvent(String title, EventCategory category) {
        return eventRepository.save(Event.builder()
                .organizerId(organizer.getId())
                .title(title)
                .description(title + " 설명입니다.")
                .venue("올림픽공원 KSPO DOME")
                .category(category)
                .build());
    }

    private EventSchedule saveSchedule(Long eventId, Instant performanceAt) {
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(performanceAt)
                .salesOpenAt(BASE_NOW.plusSeconds(3600))
                .salesCloseAt(performanceAt.minusSeconds(3600))
                .now(BASE_NOW)
                .build());
    }

    private EventImage saveImage(Long eventId, String objectKey, long currentImageCount) {
        return eventImageRepository.save(EventImage.builder()
                .eventId(eventId)
                .objectKey(objectKey)
                .contentType("image/jpeg")
                .fileSize(1024L)
                .currentImageCount(currentImageCount)
                .build());
    }
}
