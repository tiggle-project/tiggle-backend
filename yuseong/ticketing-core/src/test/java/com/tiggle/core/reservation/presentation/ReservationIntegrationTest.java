package com.tiggle.core.reservation.presentation;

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
import com.tiggle.core.organizer.domain.SeatStatus;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReservationIntegrationTest {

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
    private ReservationRepository reservationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        reservationRepository.deleteAllInBatch();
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
    @DisplayName("OPEN 회차의 AVAILABLE 좌석 1석부터 4석까지 선점하면 201 Created, Location, PENDING 예약과 HELD 좌석 상태를 반환한다")
    void createsReservationForOpenScheduleWithUpToFourSeats() throws Exception {
        Member organizer = saveOrganizer("org-rsv-1", "org-rsv-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-rsv-1", "buyer-rsv-1@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId(), "티글 록 페스티벌");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule openSchedule = saveDueOpenSchedule(event.getId(), now);
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        SeatGrade vip = saveSeatGrade(openSchedule.getId(), "VIP", 150000);
        SeatGrade rGrade = saveSeatGrade(openSchedule.getId(), "R", 110000);

        Seat seatA11 = saveSeat(openSchedule.getId(), vip.getId(), "A", "1", "1");
        Seat seatA12 = saveSeat(openSchedule.getId(), vip.getId(), "A", "1", "2");
        Seat seatB11 = saveSeat(openSchedule.getId(), rGrade.getId(), "B", "1", "1");
        Seat seatB12 = saveSeat(openSchedule.getId(), rGrade.getId(), "B", "1", "2");
        Seat untouchedSeat = saveSeat(openSchedule.getId(), rGrade.getId(), "C", "1", "1");

        // 좌표 역순으로 요청해도 응답과 저장 스냅샷이 좌표 사전순으로 정렬되는지 함께 검증합니다.
        List<Long> requestedSeatIds = List.of(seatB12.getId(), seatA12.getId(), seatB11.getId(), seatA11.getId());
        Instant beforeRequest = Instant.now();

        ResponseEntity<String> response = postReservations(
                Map.of("scheduleId", openSchedule.getId(), "seatIds", requestedSeatIds), issueAccessToken(buyer));

        Instant afterRequest = Instant.now();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode json = objectMapper.readTree(response.getBody());
        long reservationId = json.path("id").asLong();
        assertThat(reservationId).isPositive();
        assertThat(response.getHeaders().getLocation()).hasToString("/api/v1/reservations/" + reservationId);
        assertThat(json.path("scheduleId").asLong()).isEqualTo(openSchedule.getId());
        assertThat(json.path("status").asText()).isEqualTo("PENDING");
        assertThat(json.path("totalAmount").asLong()).isEqualTo(520000L);
        assertThat(json.has("memberId")).isFalse();
        assertThat(json.has("updatedAt")).isFalse();
        assertThat(json.path("confirmedAt").isNull()).isTrue();
        assertThat(json.path("expiredAt").isNull()).isTrue();
        assertThat(json.path("canceledAt").isNull()).isTrue();

        Instant expiresAt = Instant.parse(json.path("expiresAt").asText());
        Instant createdAt = Instant.parse(json.path("createdAt").asText());
        assertThat(expiresAt)
                .isBetween(beforeRequest.plus(Duration.ofMinutes(5)), afterRequest.plus(Duration.ofMinutes(5)));
        assertThat(createdAt).isBetween(beforeRequest.minusSeconds(1), afterRequest.plusSeconds(1));

        JsonNode seats = json.path("seats");
        assertThat(seats).hasSize(4);
        assertSeatSnapshotNode(seats.get(0), seatA11.getId(), "A", "1", "1", "VIP", 150000);
        assertSeatSnapshotNode(seats.get(1), seatA12.getId(), "A", "1", "2", "VIP", 150000);
        assertSeatSnapshotNode(seats.get(2), seatB11.getId(), "B", "1", "1", "R", 110000);
        assertSeatSnapshotNode(seats.get(3), seatB12.getId(), "B", "1", "2", "R", 110000);

        Reservation persisted =
                reservationRepository.findWithSeatsById(reservationId).orElseThrow();
        assertThat(persisted.getMemberId()).isEqualTo(buyer.getId());
        assertThat(persisted.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(persisted.getTotalAmount()).isEqualTo(520000L);
        assertThat(persisted.getSeats()).hasSize(4);

        assertThat(findSeatStatus(seatA11.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(findSeatStatus(seatA12.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(findSeatStatus(seatB11.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(findSeatStatus(seatB12.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(findSeatStatus(untouchedSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    @DisplayName("DB 상태가 아직 SCHEDULED라도 오픈 시각이 도래한 회차에서는 실시간 서버 시각 기준으로 좌석을 선점할 수 있다")
    void allowsReservationForDueOpenScheduleStillMarkedScheduledInDb() throws Exception {
        Member organizer = saveOrganizer("org-rsv-2", "org-rsv-2@tiggle.dev", "주최자2");
        Member buyer = saveBuyer("buyer-rsv-2", "buyer-rsv-2@tiggle.dev", "구매자2");
        Event event = saveEvent(organizer.getId(), "정각 오픈 콘서트");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule dueOpenSchedule = saveDueOpenSchedule(event.getId(), now);
        SeatGrade vip = saveSeatGrade(dueOpenSchedule.getId(), "VIP", 150000);
        Seat seat = saveSeat(dueOpenSchedule.getId(), vip.getId(), "A", "1", "1");

        ResponseEntity<String> response = postReservations(
                Map.of("scheduleId", dueOpenSchedule.getId(), "seatIds", List.of(seat.getId())),
                issueAccessToken(buyer));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(findSeatStatus(seat.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(reservationRepository.count()).isEqualTo(1L);
    }

    @Test
    @DisplayName("이미 HELD이거나 SOLD인 좌석이 포함되면 409 Conflict로 거절하고 함께 요청한 AVAILABLE 좌석도 롤백한다")
    void rejectsWhenAnySeatIsHeldOrSoldAndRollsBackAvailableSeats() throws Exception {
        Member organizer = saveOrganizer("org-rsv-3", "org-rsv-3@tiggle.dev", "주최자3");
        Member buyer = saveBuyer("buyer-rsv-3", "buyer-rsv-3@tiggle.dev", "구매자3");
        Event event = saveEvent(organizer.getId(), "롤백 검증 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule openSchedule = saveDueOpenSchedule(event.getId(), now);
        openSchedule.open();
        eventScheduleRepository.save(openSchedule);

        SeatGrade vip = saveSeatGrade(openSchedule.getId(), "VIP", 150000);
        Seat availableSeat = saveSeat(openSchedule.getId(), vip.getId(), "A", "1", "1");
        Seat heldSeat = saveSeat(openSchedule.getId(), vip.getId(), "A", "1", "2");
        Seat soldSeat = saveSeat(openSchedule.getId(), vip.getId(), "A", "1", "3");
        updateSeatStatus(heldSeat.getId(), "HELD");
        updateSeatStatus(soldSeat.getId(), "SOLD");

        String token = issueAccessToken(buyer);

        ResponseEntity<String> heldConflict = postReservations(
                Map.of("scheduleId", openSchedule.getId(), "seatIds", List.of(availableSeat.getId(), heldSeat.getId())),
                token);
        assertProblemDetail(heldConflict, HttpStatus.CONFLICT, "ORG_SEAT_NOT_AVAILABLE");
        assertThat(findSeatStatus(availableSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(findSeatStatus(heldSeat.getId())).isEqualTo(SeatStatus.HELD);
        assertThat(reservationRepository.count()).isZero();

        ResponseEntity<String> soldConflict = postReservations(
                Map.of("scheduleId", openSchedule.getId(), "seatIds", List.of(availableSeat.getId(), soldSeat.getId())),
                token);
        assertProblemDetail(soldConflict, HttpStatus.CONFLICT, "ORG_SEAT_NOT_AVAILABLE");
        assertThat(findSeatStatus(availableSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(findSeatStatus(soldSeat.getId())).isEqualTo(SeatStatus.SOLD);
        assertThat(reservationRepository.count()).isZero();
    }

    @Test
    @DisplayName("예매 오픈 전, 마감 후, 또는 CLOSED 상태 회차에 대한 좌석 선점은 409 Conflict로 거절한다")
    void rejectsReservationForNonBookableSchedules() throws Exception {
        Member organizer = saveOrganizer("org-rsv-4", "org-rsv-4@tiggle.dev", "주최자4");
        Member buyer = saveBuyer("buyer-rsv-4", "buyer-rsv-4@tiggle.dev", "구매자4");
        Event event = saveEvent(organizer.getId(), "회차 상태 검증 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule futureSchedule = saveFutureSchedule(event.getId(), now.plusSeconds(86400 * 5));
        EventSchedule dueClosedSchedule = saveDueClosedSchedule(event.getId(), now);
        EventSchedule manuallyClosedSchedule = saveDueOpenSchedule(event.getId(), now);
        manuallyClosedSchedule.close();
        eventScheduleRepository.save(manuallyClosedSchedule);

        Seat futureSeat = saveSeatWithGrade(futureSchedule.getId(), "VIP", 150000, "A", "1", "1");
        Seat dueClosedSeat = saveSeatWithGrade(dueClosedSchedule.getId(), "VIP", 150000, "A", "1", "1");
        Seat manuallyClosedSeat = saveSeatWithGrade(manuallyClosedSchedule.getId(), "VIP", 150000, "A", "1", "1");

        String token = issueAccessToken(buyer);

        assertProblemDetail(
                postReservations(
                        Map.of("scheduleId", futureSchedule.getId(), "seatIds", List.of(futureSeat.getId())), token),
                HttpStatus.CONFLICT,
                "ORG_SCHEDULE_NOT_BOOKABLE");
        assertProblemDetail(
                postReservations(
                        Map.of("scheduleId", dueClosedSchedule.getId(), "seatIds", List.of(dueClosedSeat.getId())),
                        token),
                HttpStatus.CONFLICT,
                "ORG_SCHEDULE_NOT_BOOKABLE");
        assertProblemDetail(
                postReservations(
                        Map.of(
                                "scheduleId",
                                manuallyClosedSchedule.getId(),
                                "seatIds",
                                List.of(manuallyClosedSeat.getId())),
                        token),
                HttpStatus.CONFLICT,
                "ORG_SCHEDULE_NOT_BOOKABLE");

        assertThat(findSeatStatus(futureSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(findSeatStatus(dueClosedSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(findSeatStatus(manuallyClosedSeat.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(reservationRepository.count()).isZero();
    }

    @Test
    @DisplayName("존재하지 않는 회차는 404 Not Found, 회차에 속하지 않는 좌석은 400 Bad Request로 거절한다")
    void rejectsNonExistentScheduleAndForeignScheduleSeats() throws Exception {
        Member organizer = saveOrganizer("org-rsv-5", "org-rsv-5@tiggle.dev", "주최자5");
        Member buyer = saveBuyer("buyer-rsv-5", "buyer-rsv-5@tiggle.dev", "구매자5");
        Event event = saveEvent(organizer.getId(), "소속 검증 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule schedule1 = saveDueOpenSchedule(event.getId(), now);
        EventSchedule schedule2 = saveDueOpenSchedule(event.getId(), now);
        Seat seat1 = saveSeatWithGrade(schedule1.getId(), "VIP", 150000, "A", "1", "1");
        Seat seat2 = saveSeatWithGrade(schedule2.getId(), "VIP", 150000, "A", "1", "1");

        String token = issueAccessToken(buyer);

        assertProblemDetail(
                postReservations(Map.of("scheduleId", 999999L, "seatIds", List.of(seat1.getId())), token),
                HttpStatus.NOT_FOUND,
                "ORG_SCHEDULE_NOT_FOUND");

        assertProblemDetail(
                postReservations(
                        Map.of("scheduleId", schedule1.getId(), "seatIds", List.of(seat1.getId(), seat2.getId())),
                        token),
                HttpStatus.BAD_REQUEST,
                "ORG_INVALID_SEAT_SELECTION");

        assertThat(findSeatStatus(seat1.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(findSeatStatus(seat2.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(reservationRepository.count()).isZero();
    }

    @Test
    @DisplayName("빈 좌석 목록, 비양수 식별자, 최대 좌석 수 초과, 중복 좌석 요청은 모두 400 Bad Request로 거절한다")
    void rejectsInvalidInputRequestsWith400() throws Exception {
        Member organizer = saveOrganizer("org-rsv-6", "org-rsv-6@tiggle.dev", "주최자6");
        Member buyer = saveBuyer("buyer-rsv-6", "buyer-rsv-6@tiggle.dev", "구매자6");
        Event event = saveEvent(organizer.getId(), "입력 검증 공연");

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        EventSchedule schedule = saveDueOpenSchedule(event.getId(), now);
        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        Seat s1 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        Seat s2 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "2");
        Seat s3 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "3");
        Seat s4 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "4");
        Seat s5 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "5");

        String token = issueAccessToken(buyer);

        assertProblemDetail(
                postReservations(Map.of("scheduleId", schedule.getId(), "seatIds", List.of()), token),
                HttpStatus.BAD_REQUEST,
                "COMMON_INVALID_INPUT");

        assertProblemDetail(
                postReservations(Map.of("scheduleId", 0L, "seatIds", List.of(s1.getId())), token),
                HttpStatus.BAD_REQUEST,
                "COMMON_INVALID_INPUT");

        assertProblemDetail(
                postReservations(Map.of("scheduleId", schedule.getId(), "seatIds", List.of(-1L)), token),
                HttpStatus.BAD_REQUEST,
                "COMMON_INVALID_INPUT");

        assertProblemDetail(
                postReservations(
                        Map.of(
                                "scheduleId",
                                schedule.getId(),
                                "seatIds",
                                List.of(s1.getId(), s2.getId(), s3.getId(), s4.getId(), s5.getId())),
                        token),
                HttpStatus.BAD_REQUEST,
                "RSV_INVALID_INPUT");

        assertProblemDetail(
                postReservations(
                        Map.of("scheduleId", schedule.getId(), "seatIds", List.of(s1.getId(), s1.getId())), token),
                HttpStatus.BAD_REQUEST,
                "RSV_INVALID_INPUT");

        assertThat(findSeatStatus(s1.getId())).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(reservationRepository.count()).isZero();
    }

    @Test
    @DisplayName("비인증 사용자가 좌석 선점을 요청하면 401 Unauthorized RFC 9457 응답을 반환한다")
    void returns401WhenUnauthenticated() throws Exception {
        ResponseEntity<String> response = postReservations(Map.of("scheduleId", 1L, "seatIds", List.of(1L)), null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(401);
        assertThat(json.path("code").asText()).isNotBlank();
    }

    private void assertSeatSnapshotNode(
            JsonNode node,
            Long expectedSeatId,
            String expectedSection,
            String expectedRowLabel,
            String expectedSeatNumber,
            String expectedGradeName,
            int expectedPrice) {
        assertThat(node.path("seatId").asLong()).isEqualTo(expectedSeatId);
        assertThat(node.path("section").asText()).isEqualTo(expectedSection);
        assertThat(node.path("rowLabel").asText()).isEqualTo(expectedRowLabel);
        assertThat(node.path("seatNumber").asText()).isEqualTo(expectedSeatNumber);
        assertThat(node.path("seatGradeName").asText()).isEqualTo(expectedGradeName);
        assertThat(node.path("price").asInt()).isEqualTo(expectedPrice);
        assertThat(node.has("id")).isFalse();
    }

    private void assertProblemDetail(ResponseEntity<String> response, HttpStatus expectedStatus, String expectedCode)
            throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(expectedStatus);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(expectedStatus.value());
        assertThat(json.path("code").asText()).isEqualTo(expectedCode);
    }

    private ResponseEntity<String> postReservations(Map<String, Object> body, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(
                "/api/v1/reservations", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private SeatStatus findSeatStatus(Long seatId) {
        return seatRepository.findById(seatId).orElseThrow().getStatus();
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

    private Seat saveSeatWithGrade(
            Long scheduleId, String gradeName, int price, String section, String rowLabel, String seatNumber) {
        SeatGrade grade = saveSeatGrade(scheduleId, gradeName, price);
        return saveSeat(scheduleId, grade.getId(), section, rowLabel, seatNumber);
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

    private void updateSeatStatus(Long seatId, String status) {
        jdbcTemplate.update("UPDATE seats SET status = ? WHERE id = ?", status, seatId);
    }
}
