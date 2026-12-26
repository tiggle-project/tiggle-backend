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
import java.sql.Timestamp;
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
class ReservationCancelIntegrationTest {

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
    @DisplayName("본인의 PENDING 예약을 취소하면 200 OK와 CANCELED 상태 및 canceledAt을 반환하고 좌석이 AVAILABLE로 복귀한다")
    void cancelsOwnPendingReservationAndRestoresSeatsToAvailable() throws Exception {
        Member organizer = saveOrganizer("org-cancel-1", "org-cancel-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-cancel-1", "buyer-cancel-1@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId(), "취소 테스트 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        SeatGrade standard = saveSeatGrade(schedule.getId(), "R", 110000);
        Seat seat1 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        Seat seat2 = saveSeat(schedule.getId(), standard.getId(), "A", "1", "2");

        String buyerToken = issueAccessToken(buyer);
        long reservationId =
                createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat1.getId(), seat2.getId()));

        Instant beforeCancel = Instant.now().minusSeconds(1);
        ResponseEntity<String> response = postCancel(reservationId, buyerToken);
        Instant afterCancel = Instant.now().plusSeconds(1);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("id").asLong()).isEqualTo(reservationId);
        assertThat(json.path("scheduleId").asLong()).isEqualTo(schedule.getId());
        assertThat(json.path("status").asText()).isEqualTo("CANCELED");
        assertThat(json.path("totalAmount").asLong()).isEqualTo(260000L);
        assertThat(json.path("confirmedAt").isNull()).isTrue();
        assertThat(json.path("expiredAt").isNull()).isTrue();
        assertThat(json.path("canceledAt").isTextual()).isTrue();
        Instant canceledAt = Instant.parse(json.path("canceledAt").asText());
        assertThat(canceledAt).isBetween(beforeCancel, afterCancel);
        assertThat(json.path("seats")).hasSize(2);
        assertThat(json.has("memberId")).isFalse();
        assertThat(json.has("updatedAt")).isFalse();

        Reservation saved =
                reservationRepository.findWithSeatsById(reservationId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(saved.getCanceledAt()).isNotNull();

        List<Seat> reloadedSeats = seatRepository.findAllById(List.of(seat1.getId(), seat2.getId()));
        assertThat(reloadedSeats).extracting(Seat::getStatus).containsOnly(SeatStatus.AVAILABLE);
    }

    @Test
    @DisplayName("취소 직후 같은 좌석에 대해 본인 또는 다른 구매자가 다시 선점하면 201 Created로 정상 생성된다")
    void allowsRebookingSameSeatsImmediatelyBySelfOrAnotherBuyerAfterCancel() throws Exception {
        Member organizer = saveOrganizer("org-cancel-2", "org-cancel-2@tiggle.dev", "주최자");
        Member buyerA = saveBuyer("buyer-cancel-2a", "buyer-cancel-2a@tiggle.dev", "구매자A");
        Member buyerB = saveBuyer("buyer-cancel-2b", "buyer-cancel-2b@tiggle.dev", "구매자B");
        Event event = saveEvent(organizer.getId(), "재선점 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        String tokenA = issueAccessToken(buyerA);
        String tokenB = issueAccessToken(buyerB);

        long firstReservationId = createReservationAndGetId(tokenA, schedule.getId(), List.of(seat.getId()));
        assertThat(postCancel(firstReservationId, tokenA).getStatusCode()).isEqualTo(HttpStatus.OK);

        // 취소 직후 본인이 같은 좌석을 다시 선점하고 한 번 더 취소할 수 있어야 합니다.
        ResponseEntity<String> selfRebook = postCreateReservation(tokenA, schedule.getId(), List.of(seat.getId()));
        assertThat(selfRebook.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long secondReservationId =
                objectMapper.readTree(selfRebook.getBody()).path("id").asLong();
        assertThat(secondReservationId).isNotEqualTo(firstReservationId);
        assertThat(postCancel(secondReservationId, tokenA).getStatusCode()).isEqualTo(HttpStatus.OK);

        // 취소 직후 다른 구매자도 같은 좌석을 정상 선점할 수 있어야 합니다.
        ResponseEntity<String> otherRebook = postCreateReservation(tokenB, schedule.getId(), List.of(seat.getId()));
        assertThat(otherRebook.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(seatRepository.findById(seat.getId()).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.HELD);
    }

    @Test
    @DisplayName("결제 마감 시각이 지났거나 회차가 마감된 PENDING 예약도 취소할 수 있고 마감된 회차는 재선점이 차단된다")
    void cancelsExpiredPendingReservationAndClosedSchedulePendingReservation() throws Exception {
        Member organizer = saveOrganizer("org-cancel-3", "org-cancel-3@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-cancel-3", "buyer-cancel-3@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId(), "만료 및 마감 취소 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        String buyerToken = issueAccessToken(buyer);
        long reservationId = createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat.getId()));

        // 만료 시각이 지나고 회차도 마감된 상태를 만들어 M1-3 수동 취소 허용 경계를 검증합니다.
        Instant past = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(600);
        jdbcTemplate.update("UPDATE reservations SET expires_at = ? WHERE id = ?", Timestamp.from(past), reservationId);
        jdbcTemplate.update("UPDATE event_schedules SET status = 'CLOSED' WHERE id = ?", schedule.getId());

        ResponseEntity<String> cancelResponse = postCancel(reservationId, buyerToken);
        assertThat(cancelResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper
                        .readTree(cancelResponse.getBody())
                        .path("status")
                        .asText())
                .isEqualTo("CANCELED");
        assertThat(seatRepository.findById(seat.getId()).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.AVAILABLE);

        // 회차가 CLOSED이므로 좌석이 AVAILABLE로 돌아갔더라도 재선점은 차단되어야 합니다.
        ResponseEntity<String> rebookResponse =
                postCreateReservation(buyerToken, schedule.getId(), List.of(seat.getId()));
        assertThat(rebookResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(rebookResponse.getBody()).path("code").asText())
                .isEqualTo("ORG_SCHEDULE_NOT_BOOKABLE");
    }

    @Test
    @DisplayName("좌석 해제 중 HELD가 아닌 좌석이 발견되면 409를 반환하고 예약 취소와 나머지 좌석 해제까지 모두 롤백된다")
    void rollsBackEntireCancellationWhenSeatReleaseFails() throws Exception {
        Member organizer = saveOrganizer("org-cancel-4", "org-cancel-4@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-cancel-4", "buyer-cancel-4@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId(), "롤백 검증 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        Seat seat1 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        Seat seat2 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "2");

        String buyerToken = issueAccessToken(buyer);
        long reservationId =
                createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat1.getId(), seat2.getId()));

        // 두 번째 좌석을 강제로 SOLD로 변경해 releaseSeats 실패 시 트랜잭션 전체 롤백을 유도합니다.
        jdbcTemplate.update("UPDATE seats SET status = 'SOLD' WHERE id = ?", seat2.getId());

        ResponseEntity<String> response = postCancel(reservationId, buyerToken);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("ORG_INVALID_SEAT_STATUS_TRANSITION");

        Reservation reloaded = reservationRepository.findById(reservationId).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(reloaded.getCanceledAt()).isNull();
        assertThat(seatRepository.findById(seat1.getId()).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.HELD);
        assertThat(seatRepository.findById(seat2.getId()).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.SOLD);
    }

    @Test
    @DisplayName("이미 CANCELED, EXPIRED, CONFIRMED 상태인 예약을 취소하면 모두 409 RSV_CANCEL_NOT_ALLOWED로 거절된다")
    void rejectsCancelingNonPendingReservationsWithConflict() throws Exception {
        Member organizer = saveOrganizer("org-cancel-5", "org-cancel-5@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-cancel-5", "buyer-cancel-5@tiggle.dev", "구매자");
        Event event = saveEvent(organizer.getId(), "비대기 상태 취소 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        Seat seat1 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        Seat seat2 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "2");
        Seat seat3 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "3");

        String buyerToken = issueAccessToken(buyer);
        long canceledId = createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat1.getId()));
        long expiredId = createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat2.getId()));
        long confirmedId = createReservationAndGetId(buyerToken, schedule.getId(), List.of(seat3.getId()));

        // 첫 번째 예약은 정상 취소해 CANCELED 상태로 만듭니다.
        assertThat(postCancel(canceledId, buyerToken).getStatusCode()).isEqualTo(HttpStatus.OK);

        // 두 번째와 세 번째 예약은 도메인 메서드로 각각 EXPIRED와 CONFIRMED 상태로 전이합니다.
        Reservation expiredReservation =
                reservationRepository.findById(expiredId).orElseThrow();
        expiredReservation.expire(expiredReservation.getExpiresAt());
        reservationRepository.save(expiredReservation);

        Reservation confirmedReservation =
                reservationRepository.findById(confirmedId).orElseThrow();
        confirmedReservation.confirm(confirmedReservation.getExpiresAt().minusSeconds(60));
        reservationRepository.save(confirmedReservation);

        for (long targetId : List.of(canceledId, expiredId, confirmedId)) {
            ResponseEntity<String> response = postCancel(targetId, buyerToken);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            JsonNode json = objectMapper.readTree(response.getBody());
            assertThat(json.path("code").asText()).isEqualTo("RSV_CANCEL_NOT_ALLOWED");
            assertThat(json.path("status").asInt()).isEqualTo(409);
        }
    }

    @Test
    @DisplayName("다른 구매자의 예약을 취소하려 하면 상태와 무관하게 403 RSV_ACCESS_DENIED를 반환하고 원본 상태를 유지한다")
    void rejectsCancelingOtherMembersReservationWithForbidden() throws Exception {
        Member organizer = saveOrganizer("org-cancel-6", "org-cancel-6@tiggle.dev", "주최자");
        Member buyerA = saveBuyer("buyer-cancel-6a", "buyer-cancel-6a@tiggle.dev", "구매자A");
        Member buyerB = saveBuyer("buyer-cancel-6b", "buyer-cancel-6b@tiggle.dev", "구매자B");
        Event event = saveEvent(organizer.getId(), "타인 취소 차단 콘서트");
        EventSchedule schedule = saveOpenSchedule(event.getId());
        SeatGrade vip = saveSeatGrade(schedule.getId(), "VIP", 150000);
        Seat seat1 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "1");
        Seat seat2 = saveSeat(schedule.getId(), vip.getId(), "A", "1", "2");

        String tokenA = issueAccessToken(buyerA);
        String tokenB = issueAccessToken(buyerB);
        long pendingId = createReservationAndGetId(tokenA, schedule.getId(), List.of(seat1.getId()));
        long confirmedId = createReservationAndGetId(tokenA, schedule.getId(), List.of(seat2.getId()));

        Reservation confirmedReservation =
                reservationRepository.findById(confirmedId).orElseThrow();
        confirmedReservation.confirm(confirmedReservation.getExpiresAt().minusSeconds(60));
        reservationRepository.save(confirmedReservation);

        ResponseEntity<String> pendingResponse = postCancel(pendingId, tokenB);
        assertThat(pendingResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(pendingResponse.getBody()).path("code").asText())
                .isEqualTo("RSV_ACCESS_DENIED");

        // 타인의 CONFIRMED 예약에서도 상태 정보(409) 대신 403이 먼저 반환되어야 합니다.
        ResponseEntity<String> confirmedResponse = postCancel(confirmedId, tokenB);
        assertThat(confirmedResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper
                        .readTree(confirmedResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("RSV_ACCESS_DENIED");

        assertThat(reservationRepository.findById(pendingId).orElseThrow().getStatus())
                .isEqualTo(ReservationStatus.PENDING);
        assertThat(seatRepository.findById(seat1.getId()).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.HELD);
    }

    @Test
    @DisplayName("미존재 예약은 404, 잘못된 경로 변수는 400, 비인증 요청은 401을 반환한다")
    void rejectsMissingReservationInvalidPathAndUnauthenticatedRequest() throws Exception {
        Member buyer = saveBuyer("buyer-cancel-7", "buyer-cancel-7@tiggle.dev", "구매자");
        String buyerToken = issueAccessToken(buyer);

        ResponseEntity<String> notFound = postCancel(999999L, buyerToken);
        assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(objectMapper.readTree(notFound.getBody()).path("code").asText())
                .isEqualTo("RSV_NOT_FOUND");

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(buyerToken);
        ResponseEntity<String> badRequest = restTemplate.exchange(
                "/api/v1/reservations/not-a-number/cancel", HttpMethod.POST, new HttpEntity<>(headers), String.class);
        assertThat(badRequest.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<String> unauthenticated =
                restTemplate.exchange("/api/v1/reservations/1/cancel", HttpMethod.POST, HttpEntity.EMPTY, String.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private long createReservationAndGetId(String accessToken, Long scheduleId, List<Long> seatIds) throws Exception {
        ResponseEntity<String> response = postCreateReservation(accessToken, scheduleId, seatIds);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(response.getBody()).path("id").asLong();
    }

    private ResponseEntity<String> postCreateReservation(String accessToken, Long scheduleId, List<Long> seatIds) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> body = Map.of("scheduleId", scheduleId, "seatIds", seatIds);
        return restTemplate.exchange(
                "/api/v1/reservations", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> postCancel(long reservationId, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return restTemplate.exchange(
                "/api/v1/reservations/" + reservationId + "/cancel",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                String.class);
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

    private EventSchedule saveOpenSchedule(Long eventId) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant pastBase = now.minusSeconds(120);
        EventSchedule schedule = EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(now.plusSeconds(86400 * 5))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(now.plusSeconds(86400 * 4))
                .now(pastBase)
                .build();
        schedule.open();
        return eventScheduleRepository.save(schedule);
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
}
