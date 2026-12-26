package com.tiggle.core.organizer.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EventQueryIntegrationTest {

    private static final String ORGANIZER_EVENTS_PATH = "/api/v1/organizer/events";
    private static final String PUBLIC_EVENTS_PATH = "/api/v1/events";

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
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
    @DisplayName("ORGANIZER가 내 행사 목록을 조회하면 본인 행사와 회차별 판매 현황만 반환하며 타 주최자 행사는 제외된다")
    void getsOnlyOwnEventsWithScheduleSalesSummaries() throws Exception {
        Member owner = saveOrganizer("org-my-1", "org-my-1@tiggle.dev", "주최자1");
        Member other = saveOrganizer("org-my-2", "org-my-2@tiggle.dev", "주최자2");

        Event ownEventWithSchedule = saveEvent(owner.getId(), "내 콘서트", EventCategory.CONCERT);
        Event ownEventWithoutSchedule = saveEvent(owner.getId(), "회차 없는 전시", EventCategory.EXHIBITION);
        Event otherEvent = saveEvent(other.getId(), "남의 뮤지컬", EventCategory.MUSICAL);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule lateSchedule = saveFutureSchedule(ownEventWithSchedule.getId(), now.plusSeconds(86400 * 10));
        EventSchedule earlySchedule = saveDueOpenSchedule(ownEventWithSchedule.getId(), now);
        earlySchedule.open();
        eventScheduleRepository.save(earlySchedule);

        SeatGrade vip = saveSeatGrade(earlySchedule.getId(), "VIP", 150000);
        saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "1");
        Seat heldSeat = saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "2");
        Seat soldSeat1 = saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "3");
        Seat soldSeat2 = saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "4");
        updateSeatStatus(heldSeat.getId(), "HELD");
        updateSeatStatus(soldSeat1.getId(), "SOLD");
        updateSeatStatus(soldSeat2.getId(), "SOLD");

        saveFutureSchedule(otherEvent.getId(), now.plusSeconds(86400 * 7));

        ResponseEntity<String> response = get(ORGANIZER_EVENTS_PATH, issueAccessToken(owner));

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
        assertThat(items.get(0).path("id").asLong()).isEqualTo(ownEventWithoutSchedule.getId());
        assertThat(items.get(0).has("description")).isFalse();
        assertThat(items.get(0).path("schedules")).isEmpty();

        JsonNode eventWithScheduleNode = items.get(1);
        assertThat(eventWithScheduleNode.path("id").asLong()).isEqualTo(ownEventWithSchedule.getId());
        JsonNode schedulesNode = eventWithScheduleNode.path("schedules");
        assertThat(schedulesNode).hasSize(2);
        // 회차는 공연 일시 오름차순으로 정렬된다.
        assertThat(schedulesNode.get(0).path("id").asLong()).isEqualTo(earlySchedule.getId());
        assertThat(schedulesNode.get(0).path("status").asText()).isEqualTo("OPEN");
        assertThat(schedulesNode.get(0).path("totalSeatCount").asLong()).isEqualTo(4L);
        assertThat(schedulesNode.get(0).path("heldSeatCount").asLong()).isEqualTo(1L);
        assertThat(schedulesNode.get(0).path("soldSeatCount").asLong()).isEqualTo(2L);

        assertThat(schedulesNode.get(1).path("id").asLong()).isEqualTo(lateSchedule.getId());
        assertThat(schedulesNode.get(1).path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(schedulesNode.get(1).path("totalSeatCount").asLong()).isZero();
        assertThat(schedulesNode.get(1).path("heldSeatCount").asLong()).isZero();
        assertThat(schedulesNode.get(1).path("soldSeatCount").asLong()).isZero();
    }

    @Test
    @DisplayName("DB 상태가 아직 SCHEDULED라도 오픈 또는 마감 시각이 도래한 회차는 EVT-02와 ORG-02에서 유효 상태로 반환된다")
    void returnsEffectiveScheduleStatusForDueSchedulesInEventDetailAndMyEvents() throws Exception {
        Member owner = saveOrganizer("org-effective-1", "org-effective-1@tiggle.dev", "유효상태주최자");
        Event event = saveEvent(owner.getId(), "실시간 상태 검증 공연", EventCategory.CONCERT);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule dueClosedSchedule = saveDueClosedSchedule(event.getId(), now);
        EventSchedule dueOpenSchedule = saveDueOpenSchedule(event.getId(), now);
        EventSchedule futureSchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 10));

        ResponseEntity<String> detailResponse = get(PUBLIC_EVENTS_PATH + "/" + event.getId(), null);
        assertThat(detailResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode detailSchedules =
                objectMapper.readTree(detailResponse.getBody()).path("schedules");
        assertThat(detailSchedules).hasSize(3);
        assertThat(detailSchedules.get(0).path("id").asLong()).isEqualTo(dueClosedSchedule.getId());
        assertThat(detailSchedules.get(0).path("status").asText()).isEqualTo("CLOSED");
        assertThat(detailSchedules.get(1).path("id").asLong()).isEqualTo(dueOpenSchedule.getId());
        assertThat(detailSchedules.get(1).path("status").asText()).isEqualTo("OPEN");
        assertThat(detailSchedules.get(2).path("id").asLong()).isEqualTo(futureSchedule.getId());
        assertThat(detailSchedules.get(2).path("status").asText()).isEqualTo("SCHEDULED");

        ResponseEntity<String> myEventsResponse = get(ORGANIZER_EVENTS_PATH, issueAccessToken(owner));
        assertThat(myEventsResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode mySchedules = objectMapper
                .readTree(myEventsResponse.getBody())
                .path("items")
                .get(0)
                .path("schedules");
        assertThat(mySchedules).hasSize(3);
        assertThat(mySchedules.get(0).path("status").asText()).isEqualTo("CLOSED");
        assertThat(mySchedules.get(1).path("status").asText()).isEqualTo("OPEN");
        assertThat(mySchedules.get(2).path("status").asText()).isEqualTo("SCHEDULED");
    }

    @Test
    @DisplayName("내 행사 목록 조회 시 허용된 sort와 size 상한 보정, 페이지네이션 경계가 정상 동작한다")
    void supportsWhitelistedSortAndSizeUpperBoundAndPagination() throws Exception {
        Member owner = saveOrganizer("org-sort-1", "org-sort-1@tiggle.dev", "정렬주최자");
        saveEvent(owner.getId(), "가나다 콘서트", EventCategory.CONCERT);
        saveEvent(owner.getId(), "다라마 콘서트", EventCategory.CONCERT);
        saveEvent(owner.getId(), "나바사 콘서트", EventCategory.CONCERT);

        String token = issueAccessToken(owner);

        ResponseEntity<String> sortedByTitle = get(ORGANIZER_EVENTS_PATH + "?page=0&size=2&sort=title,asc", token);
        assertThat(sortedByTitle.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page0 = objectMapper.readTree(sortedByTitle.getBody());
        assertThat(page0.path("items")).hasSize(2);
        assertThat(page0.path("items").get(0).path("title").asText()).isEqualTo("가나다 콘서트");
        assertThat(page0.path("items").get(1).path("title").asText()).isEqualTo("나바사 콘서트");
        assertThat(page0.path("hasNext").asBoolean()).isTrue();

        ResponseEntity<String> lastPageResponse = get(ORGANIZER_EVENTS_PATH + "?page=1&size=2&sort=title,asc", token);
        assertThat(lastPageResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page1 = objectMapper.readTree(lastPageResponse.getBody());
        assertThat(page1.path("items")).hasSize(1);
        assertThat(page1.path("items").get(0).path("title").asText()).isEqualTo("다라마 콘서트");
        assertThat(page1.path("hasNext").asBoolean()).isFalse();

        ResponseEntity<String> cappedSizeResponse = get(ORGANIZER_EVENTS_PATH + "?page=0&size=150&sort=id,asc", token);
        assertThat(cappedSizeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode cappedJson = objectMapper.readTree(cappedSizeResponse.getBody());
        assertThat(cappedJson.path("size").asInt()).isEqualTo(100);
        assertThat(cappedJson.path("items")).hasSize(3);
    }

    @Test
    @DisplayName("내 행사 목록 조회 시 미허용 sort, 잘못된 정렬 방향, 음수 page, 0 이하 size는 400 Bad Request를 반환한다")
    void rejectsInvalidPaginationAndSortParameters() {
        Member owner = saveOrganizer("org-invalid-1", "org-invalid-1@tiggle.dev", "검증주최자");
        String token = issueAccessToken(owner);

        assertThat(get(ORGANIZER_EVENTS_PATH + "?sort=venue,asc", token).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(ORGANIZER_EVENTS_PATH + "?sort=createdAt,up", token).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(ORGANIZER_EVENTS_PATH + "?page=-1", token).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(get(ORGANIZER_EVENTS_PATH + "?size=0", token).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("BUYER나 비인증 사용자가 내 행사 목록을 호출하면 각각 403 Forbidden, 401 Unauthorized를 반환한다")
    void rejectsBuyerAndUnauthenticatedAccessToMyEvents() {
        Member buyer = saveBuyer("buyer-my-1", "buyer-my-1@tiggle.dev", "구매자");

        assertThat(get(ORGANIZER_EVENTS_PATH, issueAccessToken(buyer)).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(get(ORGANIZER_EVENTS_PATH, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("비인증 포함 누구나 행사 상세를 조회하면 organizerId를 제외한 정보, 이미지 URL, 회차 및 등급별 좌석 수를 반환한다")
    void getsPublicEventDetailWithoutAuthentication() throws Exception {
        Member owner = saveOrganizer("org-detail-1", "org-detail-1@tiggle.dev", "상세주최자");
        Event event = saveEvent(owner.getId(), "2026 티글 라이브", EventCategory.FESTIVAL);

        String firstObjectKey = EventImage.generateObjectKey(event.getId(), "image/jpeg");
        String secondObjectKey = EventImage.generateObjectKey(event.getId(), "image/png");
        EventImage firstImage = saveImage(event.getId(), firstObjectKey, 0L);
        EventImage secondImage = saveImage(event.getId(), secondObjectKey, 1L);

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule lateSchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 10));
        EventSchedule earlySchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 3));

        SeatGrade vip = saveSeatGrade(earlySchedule.getId(), "VIP", 180000);
        SeatGrade unusedR = saveSeatGrade(earlySchedule.getId(), "R", 120000);
        saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "1");
        saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "2");
        saveSeat(earlySchedule.getId(), vip.getId(), "A", "1", "3");

        ResponseEntity<String> response = get(PUBLIC_EVENTS_PATH + "/" + event.getId(), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("id").asLong()).isEqualTo(event.getId());
        assertThat(json.has("organizerId")).isFalse();
        assertThat(json.path("title").asText()).isEqualTo("2026 티글 라이브");
        assertThat(json.path("description").asText()).isEqualTo("2026 티글 라이브 설명입니다.");
        assertThat(json.path("venue").asText()).isEqualTo("올림픽공원 KSPO DOME");
        assertThat(json.path("category").asText()).isEqualTo("FESTIVAL");
        assertThat(json.path("createdAt").asText()).isNotBlank();
        assertThat(json.path("updatedAt").asText()).isNotBlank();

        JsonNode imagesNode = json.path("images");
        assertThat(imagesNode).hasSize(2);
        assertThat(imagesNode.get(0).path("id").asLong()).isEqualTo(firstImage.getId());
        assertThat(imagesNode.get(0).path("url").asText()).isEqualTo("https://cdn.tiggle.test/" + firstObjectKey);
        assertThat(imagesNode.get(1).path("id").asLong()).isEqualTo(secondImage.getId());
        assertThat(imagesNode.get(1).path("url").asText()).isEqualTo("https://cdn.tiggle.test/" + secondObjectKey);

        JsonNode schedulesNode = json.path("schedules");
        assertThat(schedulesNode).hasSize(2);
        assertThat(schedulesNode.get(0).path("id").asLong()).isEqualTo(earlySchedule.getId());
        assertThat(schedulesNode.get(0).path("totalSeatCount").asLong()).isEqualTo(3L);
        JsonNode earlyGrades = schedulesNode.get(0).path("grades");
        assertThat(earlyGrades).hasSize(2);
        assertThat(earlyGrades.get(0).path("id").asLong()).isEqualTo(vip.getId());
        assertThat(earlyGrades.get(0).path("name").asText()).isEqualTo("VIP");
        assertThat(earlyGrades.get(0).path("price").asInt()).isEqualTo(180000);
        assertThat(earlyGrades.get(0).path("seatCount").asLong()).isEqualTo(3L);
        assertThat(earlyGrades.get(1).path("id").asLong()).isEqualTo(unusedR.getId());
        assertThat(earlyGrades.get(1).path("name").asText()).isEqualTo("R");
        assertThat(earlyGrades.get(1).path("price").asInt()).isEqualTo(120000);
        assertThat(earlyGrades.get(1).path("seatCount").asLong()).isZero();

        assertThat(schedulesNode.get(1).path("id").asLong()).isEqualTo(lateSchedule.getId());
        assertThat(schedulesNode.get(1).path("totalSeatCount").asLong()).isZero();
        assertThat(schedulesNode.get(1).path("grades")).isEmpty();
    }

    @Test
    @DisplayName("이미지와 회차가 없는 행사 상세 조회 시 빈 배열로 정상 응답한다")
    void getsPublicEventDetailWithEmptyImagesAndSchedules() throws Exception {
        Member owner = saveOrganizer("org-empty-1", "org-empty-1@tiggle.dev", "빈상세주최자");
        Event event = saveEvent(owner.getId(), "준비 중 행사", EventCategory.ETC);

        ResponseEntity<String> response = get(PUBLIC_EVENTS_PATH + "/" + event.getId(), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("images")).isEmpty();
        assertThat(json.path("schedules")).isEmpty();
    }

    @Test
    @DisplayName("존재하지 않는 행사 상세 조회 시 404 Not Found를 반환한다")
    void returns404WhenEventDetailDoesNotExist() throws Exception {
        ResponseEntity<String> response = get(PUBLIC_EVENTS_PATH + "/999999", null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("code").asText()).isEqualTo("ORG_EVENT_NOT_FOUND");
    }

    private ResponseEntity<String> get(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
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

    private Member saveBuyer(String providerId, String email, String name) {
        return memberRepository.save(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name(name)
                .build());
    }

    private String issueAccessToken(Member member) {
        return authTokenService.issueTokens(member.getId()).accessToken().token();
    }

    private Event saveEvent(Long organizerId, String title, EventCategory category) {
        return eventRepository.save(Event.builder()
                .organizerId(organizerId)
                .title(title)
                .description(title + " 설명입니다.")
                .venue("올림픽공원 KSPO DOME")
                .category(category)
                .build());
    }

    private EventSchedule saveFutureSchedule(Long eventId, Instant performanceAt) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(performanceAt)
                .salesOpenAt(now.plusSeconds(3600))
                .salesCloseAt(performanceAt.minusSeconds(3600))
                .now(now)
                .build());
    }

    private EventSchedule saveDueOpenSchedule(Long eventId, Instant now) {
        Instant pastBase = now.minusSeconds(120);
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(now.plusSeconds(86400 * 5))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(now.plusSeconds(86400 * 4))
                .now(pastBase)
                .build());
    }

    private EventSchedule saveDueClosedSchedule(Long eventId, Instant now) {
        Instant pastBase = now.minusSeconds(7200);
        return eventScheduleRepository.save(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(now.plusSeconds(3600))
                .salesOpenAt(pastBase.plusSeconds(1800))
                .salesCloseAt(now.minusSeconds(60))
                .now(pastBase)
                .build());
    }

    private void updateSeatStatus(Long seatId, String status) {
        jdbcTemplate.update("UPDATE seats SET status = ? WHERE id = ?", status, seatId);
    }

    private SeatGrade saveSeatGrade(Long scheduleId, String name, int price) {
        return seatGradeRepository.save(SeatGrade.builder()
                .scheduleId(scheduleId)
                .name(name)
                .price(price)
                .build());
    }

    private Seat saveSeat(Long scheduleId, Long seatGradeId, String section, String rowLabel, String seatNumber) {
        return seatRepository.save(Seat.builder()
                .scheduleId(scheduleId)
                .seatGradeId(seatGradeId)
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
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
