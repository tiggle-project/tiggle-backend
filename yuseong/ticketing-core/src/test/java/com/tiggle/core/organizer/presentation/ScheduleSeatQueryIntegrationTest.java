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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ScheduleSeatQueryIntegrationTest {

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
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
    @DisplayName("로그인한 BUYER, ORGANIZER, ADMIN은 회차 좌석과 등급별 잔여석 요약, 좌표 사전순 정렬 목록을 200 OK로 조회할 수 있다")
    void allowsAuthenticatedRolesAndReturnsCoordinateOrderedSeatsWithGradeAvailability() throws Exception {
        Member organizer = saveOrganizer("org-seat-1", "org-seat-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-seat-1", "buyer-seat-1@tiggle.dev", "구매자");
        Member admin = saveAdmin("admin-seat-1", "admin-seat-1@tiggle.dev", "관리자");

        Event event = saveEvent(organizer.getId(), "티글 라이브 콘서트");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule schedule = saveDueOpenSchedule(event.getId(), now);
        schedule.open();
        eventScheduleRepository.save(schedule);

        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        SeatGrade rGrade = saveSeatGrade(schedule.getId(), "R", 110000);
        SeatGrade sGrade = saveSeatGrade(schedule.getId(), "S", 80000);

        // 등록 순서가 아닌 좌표 사전순(section, rowLabel, seatNumber) 정렬을 검증하기 위해 의도적으로 역순으로 저장합니다.
        Seat seatB11 = saveSeat(schedule.getId(), rGrade.getId(), "B", "1", "1");
        Seat seatA21 = saveSeat(schedule.getId(), vip.getId(), "A", "2", "1");
        Seat seatA12 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "2");
        Seat seatA11 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        updateSeatStatus(seatA12.getId(), "HELD");
        updateSeatStatus(seatA21.getId(), "SOLD");

        String path = seatsPath(schedule.getId());
        ResponseEntity<String> buyerResponse = get(path, issueAccessToken(buyer));

        assertThat(buyerResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(buyerResponse.getBody());
        assertThat(json.path("scheduleId").asLong()).isEqualTo(schedule.getId());
        assertThat(json.path("eventId").asLong()).isEqualTo(event.getId());
        assertThat(Instant.parse(json.path("performanceAt").asText())).isEqualTo(schedule.getPerformanceAt());
        assertThat(Instant.parse(json.path("salesOpenAt").asText())).isEqualTo(schedule.getSalesOpenAt());
        assertThat(Instant.parse(json.path("salesCloseAt").asText())).isEqualTo(schedule.getSalesCloseAt());
        assertThat(json.path("status").asText()).isEqualTo("OPEN");

        JsonNode grades = json.path("grades");
        assertThat(grades).hasSize(3);
        assertThat(grades.get(0).path("id").asLong()).isEqualTo(vip.getId());
        assertThat(grades.get(0).path("name").asText()).isEqualTo("VIP");
        assertThat(grades.get(0).path("price").asInt()).isEqualTo(150000);
        assertThat(grades.get(0).path("totalSeatCount").asLong()).isEqualTo(3L);
        assertThat(grades.get(0).path("availableSeatCount").asLong()).isEqualTo(1L);

        assertThat(grades.get(1).path("id").asLong()).isEqualTo(rGrade.getId());
        assertThat(grades.get(1).path("name").asText()).isEqualTo("R");
        assertThat(grades.get(1).path("price").asInt()).isEqualTo(110000);
        assertThat(grades.get(1).path("totalSeatCount").asLong()).isEqualTo(1L);
        assertThat(grades.get(1).path("availableSeatCount").asLong()).isEqualTo(1L);

        assertThat(grades.get(2).path("id").asLong()).isEqualTo(sGrade.getId());
        assertThat(grades.get(2).path("name").asText()).isEqualTo("S");
        assertThat(grades.get(2).path("price").asInt()).isEqualTo(80000);
        assertThat(grades.get(2).path("totalSeatCount").asLong()).isZero();
        assertThat(grades.get(2).path("availableSeatCount").asLong()).isZero();

        JsonNode seats = json.path("seats");
        assertThat(seats).hasSize(4);
        assertSeatNode(seats.get(0), seatA11.getId(), vip.getId(), "A", "1", "1", "AVAILABLE");
        assertSeatNode(seats.get(1), seatA12.getId(), vip.getId(), "A", "1", "2", "HELD");
        assertSeatNode(seats.get(2), seatA21.getId(), vip.getId(), "A", "2", "1", "SOLD");
        assertSeatNode(seats.get(3), seatB11.getId(), rGrade.getId(), "B", "1", "1", "AVAILABLE");

        assertThat(get(path, issueAccessToken(organizer)).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(get(path, issueAccessToken(admin)).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("오픈 전, 마감 후, 그리고 DB 상태가 아직 SCHEDULED인 오픈 도래 회차도 200 OK와 실시간 유효 상태를 반환한다")
    void returnsEffectiveStatusForScheduledDueOpenAndClosedSchedules() throws Exception {
        Member organizer = saveOrganizer("org-seat-2", "org-seat-2@tiggle.dev", "주최자2");
        Member buyer = saveBuyer("buyer-seat-2", "buyer-seat-2@tiggle.dev", "구매자2");
        Event event = saveEvent(organizer.getId(), "유효 상태 검증 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule futureSchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 5));
        EventSchedule dueOpenSchedule = saveDueOpenSchedule(event.getId(), now);
        EventSchedule dueClosedSchedule = saveDueClosedSchedule(event.getId(), now);
        EventSchedule manuallyClosedSchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 7));
        manuallyClosedSchedule.close();
        eventScheduleRepository.save(manuallyClosedSchedule);

        String token = issueAccessToken(buyer);

        assertScheduleStatus(futureSchedule.getId(), token, "SCHEDULED");
        assertScheduleStatus(dueOpenSchedule.getId(), token, "OPEN");
        assertScheduleStatus(dueClosedSchedule.getId(), token, "CLOSED");
        assertScheduleStatus(manuallyClosedSchedule.getId(), token, "CLOSED");
    }

    @Test
    @DisplayName("좌석이 아직 등록되지 않은 회차를 조회하면 빈 등급과 좌석 배열로 200 OK를 반환한다")
    void returnsEmptyGradesAndSeatsWhenScheduleHasNoSeatLayout() throws Exception {
        Member organizer = saveOrganizer("org-seat-3", "org-seat-3@tiggle.dev", "주최자3");
        Member buyer = saveBuyer("buyer-seat-3", "buyer-seat-3@tiggle.dev", "구매자3");
        Event event = saveEvent(organizer.getId(), "좌석 미등록 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule schedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 3));

        ResponseEntity<String> response = get(seatsPath(schedule.getId()), issueAccessToken(buyer));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("scheduleId").asLong()).isEqualTo(schedule.getId());
        assertThat(json.path("status").asText()).isEqualTo("SCHEDULED");
        assertThat(json.path("grades")).isEmpty();
        assertThat(json.path("seats")).isEmpty();
    }

    @Test
    @DisplayName("비인증 사용자가 회차 좌석을 조회하면 401 Unauthorized RFC 9457 응답을 반환한다")
    void returns401ProblemDetailWhenUnauthenticated() throws Exception {
        ResponseEntity<String> response = get(seatsPath(1L), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(401);
        assertThat(json.path("code").asText()).isNotBlank();
    }

    @Test
    @DisplayName("존재하지 않는 회차의 좌석을 조회하면 404 Not Found와 ORG_SCHEDULE_NOT_FOUND 코드를 반환한다")
    void returns404WhenScheduleDoesNotExist() throws Exception {
        Member buyer = saveBuyer("buyer-seat-4", "buyer-seat-4@tiggle.dev", "구매자4");

        ResponseEntity<String> response = get(seatsPath(999999L), issueAccessToken(buyer));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(404);
        assertThat(json.path("code").asText()).isEqualTo("ORG_SCHEDULE_NOT_FOUND");
    }

    private void assertSeatNode(
            JsonNode node,
            Long expectedId,
            Long expectedGradeId,
            String expectedSection,
            String expectedRowLabel,
            String expectedSeatNumber,
            String expectedStatus) {
        assertThat(node.path("id").asLong()).isEqualTo(expectedId);
        assertThat(node.path("seatGradeId").asLong()).isEqualTo(expectedGradeId);
        assertThat(node.path("section").asText()).isEqualTo(expectedSection);
        assertThat(node.path("rowLabel").asText()).isEqualTo(expectedRowLabel);
        assertThat(node.path("seatNumber").asText()).isEqualTo(expectedSeatNumber);
        assertThat(node.path("status").asText()).isEqualTo(expectedStatus);
        assertThat(node.has("gradeName")).isFalse();
        assertThat(node.has("price")).isFalse();
    }

    private void assertScheduleStatus(Long scheduleId, String token, String expectedStatus) throws Exception {
        ResponseEntity<String> response = get(seatsPath(scheduleId), token);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asText()).isEqualTo(expectedStatus);
    }

    private String seatsPath(Long scheduleId) {
        return "/api/v1/schedules/" + scheduleId + "/seats";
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

    private Member saveAdmin(String providerId, String email, String name) {
        return memberRepository.save(Member.createAdmin(SocialProvider.GOOGLE, providerId, email, name));
    }

    private String issueAccessToken(Member member) {
        return authTokenService.issueTokens(member.getId()).accessToken().token();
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
}
