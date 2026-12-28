package com.tiggle.core.reservation.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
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
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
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
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MemberWithdrawalReservationIntegrationTest {

    private static final String MEMBERS_ME_PATH = "/api/v1/members/me";
    private static final String REFRESH_PATH = "/api/v1/auth/token/refresh";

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
        restTemplate.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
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
    @DisplayName("PENDING 예약이 있는 회원은 탈퇴가 409 RSV_ACTIVE_RESERVATION_EXISTS로 거절되고 ACTIVE 상태와 토큰이 유지된다")
    void rejectsWithdrawalWhenPendingReservationExists() throws Exception {
        Member organizer = saveOrganizer("org-wd-1", "org-wd-1@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-wd-1", "buyer-wd-1@tiggle.dev", "구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "탈퇴 차단 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        IssuedTokenPair tokens = authTokenService.issueTokens(buyer.getId());
        String accessToken = tokens.accessToken().token();
        createReservationAndGetId(accessToken, schedule.getId(), List.of(seat.getId()));

        ResponseEntity<String> withdrawResponse = deleteMe(accessToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        JsonNode body = objectMapper.readTree(withdrawResponse.getBody());
        assertThat(body.path("code").asText()).isEqualTo("RSV_ACTIVE_RESERVATION_EXISTS");
        assertThat(body.path("detail").asText()).isEqualTo("진행 중인 예약이 있어 탈퇴할 수 없습니다.");

        Member reloaded = memberRepository.findById(buyer.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(reloaded.getWithdrawnAt()).isNull();

        assertThat(getMe(accessToken).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(postRefresh(tokens.refreshToken().token()).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("결제 마감 시각이 지났더라도 DB 상태가 PENDING이면 수동 취소 전까지 탈퇴가 409로 거절된다")
    void rejectsWithdrawalWhenOverduePendingReservationExists() throws Exception {
        Member organizer = saveOrganizer("org-wd-2", "org-wd-2@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-wd-2", "buyer-wd-2@tiggle.dev", "구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "만료 대기 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        String accessToken = issueAccessToken(buyer);
        long reservationId = createReservationAndGetId(accessToken, schedule.getId(), List.of(seat.getId()));

        Instant past = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(600);
        jdbcTemplate.update("UPDATE reservations SET expires_at = ? WHERE id = ?", Timestamp.from(past), reservationId);

        ResponseEntity<String> withdrawResponse = deleteMe(accessToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper
                        .readTree(withdrawResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("RSV_ACTIVE_RESERVATION_EXISTS");
        assertThat(memberRepository.findById(buyer.getId()).orElseThrow().getStatus())
                .isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    @DisplayName("CONFIRMED 예약이 있는 회원은 탈퇴가 409 RSV_ACTIVE_RESERVATION_EXISTS로 거절된다")
    void rejectsWithdrawalWhenConfirmedReservationExists() throws Exception {
        Member organizer = saveOrganizer("org-wd-3", "org-wd-3@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-wd-3", "buyer-wd-3@tiggle.dev", "구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "확정 예약 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "R", 120000, "B", "1", "1");

        String accessToken = issueAccessToken(buyer);
        long reservationId = createReservationAndGetId(accessToken, schedule.getId(), List.of(seat.getId()));

        Reservation reservation = reservationRepository.findById(reservationId).orElseThrow();
        reservation.confirm(reservation.getExpiresAt().minusSeconds(60));
        reservationRepository.save(reservation);

        ResponseEntity<String> withdrawResponse = deleteMe(accessToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper
                        .readTree(withdrawResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("RSV_ACTIVE_RESERVATION_EXISTS");
        assertThat(memberRepository.findById(buyer.getId()).orElseThrow().getStatus())
                .isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    @DisplayName("PENDING 예약을 취소해 CANCELED 상태만 남은 회원은 204로 정상 탈퇴하고 토큰이 회수된다")
    void allowsWithdrawalAfterCancelingPendingReservation() throws Exception {
        Member organizer = saveOrganizer("org-wd-4", "org-wd-4@tiggle.dev", "주최자");
        Member buyer = saveBuyer("buyer-wd-4", "buyer-wd-4@tiggle.dev", "구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "취소 후 탈퇴 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        IssuedTokenPair tokens = authTokenService.issueTokens(buyer.getId());
        String accessToken = tokens.accessToken().token();
        long reservationId = createReservationAndGetId(accessToken, schedule.getId(), List.of(seat.getId()));
        assertThat(postCancel(reservationId, accessToken).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> withdrawResponse = deleteMe(accessToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        Member reloaded = memberRepository.findById(buyer.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(reloaded.getWithdrawnAt()).isNotNull();

        assertThat(getMe(accessToken).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(postRefresh(tokens.refreshToken().token()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("EXPIRED 예약만 남은 회원과 예약 이력이 없는 회원은 다른 회원의 진행 중 예약이 있어도 204로 정상 탈퇴한다")
    void allowsWithdrawalWithExpiredOnlyOrNoReservations() throws Exception {
        Member organizer = saveOrganizer("org-wd-5", "org-wd-5@tiggle.dev", "주최자");
        Member otherBuyer = saveBuyer("buyer-wd-5-other", "buyer-wd-5-other@tiggle.dev", "타구매자");
        Member expiredOnlyBuyer = saveBuyer("buyer-wd-5-exp", "buyer-wd-5-exp@tiggle.dev", "만료회원");
        Member cleanBuyer = saveBuyer("buyer-wd-5-clean", "buyer-wd-5-clean@tiggle.dev", "무예약회원");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "허용 탈퇴 콘서트").getId());
        Seat otherSeat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");
        Seat expiredSeat = saveSeatWithGrade(schedule.getId(), "R", 120000, "A", "1", "2");

        // 다른 회원의 진행 중 예약이 본인 탈퇴를 막지 않음을 함께 확인합니다.
        createReservationAndGetId(issueAccessToken(otherBuyer), schedule.getId(), List.of(otherSeat.getId()));

        IssuedTokenPair expiredTokens = authTokenService.issueTokens(expiredOnlyBuyer.getId());
        long expiredReservationId = createReservationAndGetId(
                expiredTokens.accessToken().token(), schedule.getId(), List.of(expiredSeat.getId()));
        Reservation expiredReservation =
                reservationRepository.findById(expiredReservationId).orElseThrow();
        expiredReservation.expire(expiredReservation.getExpiresAt());
        reservationRepository.save(expiredReservation);

        IssuedTokenPair cleanTokens = authTokenService.issueTokens(cleanBuyer.getId());

        ResponseEntity<String> expiredBuyerWithdraw =
                deleteMe(expiredTokens.accessToken().token());
        assertThat(expiredBuyerWithdraw.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(memberRepository
                        .findById(expiredOnlyBuyer.getId())
                        .orElseThrow()
                        .getStatus())
                .isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(getMe(expiredTokens.accessToken().token()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(postRefresh(expiredTokens.refreshToken().token()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<String> cleanBuyerWithdraw =
                deleteMe(cleanTokens.accessToken().token());
        assertThat(cleanBuyerWithdraw.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(memberRepository.findById(cleanBuyer.getId()).orElseThrow().getStatus())
                .isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(getMe(cleanTokens.accessToken().token()).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(postRefresh(cleanTokens.refreshToken().token()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("진행 중인 예약이 있는 ADMIN이 탈퇴를 요청하면 예약 오류보다 AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED를 먼저 반환한다")
    void prioritizesAdminCheckOverReservationGuard() throws Exception {
        Member admin = saveAdmin("admin-wd-6", "admin-wd-6@tiggle.dev", "관리자");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Reservation adminReservation = Reservation.builder()
                .memberId(admin.getId())
                .scheduleId(1L)
                .seatSnapshots(List.of(ReservationSeatSnapshot.builder()
                        .seatId(100L)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber("1")
                        .seatGradeName("VIP")
                        .price(150000)
                        .build()))
                .maxSeats(4)
                .expiresAt(now.plusSeconds(300))
                .now(now)
                .build();
        reservationRepository.save(adminReservation);

        String adminToken = issueAccessToken(admin);
        ResponseEntity<String> withdrawResponse = deleteMe(adminToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper
                        .readTree(withdrawResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED");
    }

    @Test
    @DisplayName("진행 중인 예약이 있는 ORGANIZER 회원도 탈퇴가 409 RSV_ACTIVE_RESERVATION_EXISTS로 거절된다")
    void rejectsOrganizerWithdrawalWhenPendingReservationExists() throws Exception {
        Member organizer = saveOrganizer("org-wd-7", "org-wd-7@tiggle.dev", "주최자겸구매자");
        EventSchedule schedule =
                saveOpenSchedule(saveEvent(organizer.getId(), "주최자 예매 콘서트").getId());
        Seat seat = saveSeatWithGrade(schedule.getId(), "VIP", 150000, "A", "1", "1");

        String organizerToken = issueAccessToken(organizer);
        createReservationAndGetId(organizerToken, schedule.getId(), List.of(seat.getId()));

        ResponseEntity<String> withdrawResponse = deleteMe(organizerToken);

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper
                        .readTree(withdrawResponse.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("RSV_ACTIVE_RESERVATION_EXISTS");
        assertThat(memberRepository.findById(organizer.getId()).orElseThrow().getStatus())
                .isEqualTo(MemberStatus.ACTIVE);
    }

    private long createReservationAndGetId(String accessToken, Long scheduleId, List<Long> seatIds) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> body = Map.of("scheduleId", scheduleId, "seatIds", seatIds);
        ResponseEntity<String> response = restTemplate.exchange(
                "/api/v1/reservations", HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return objectMapper.readTree(response.getBody()).path("id").asLong();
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

    private ResponseEntity<String> deleteMe(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return restTemplate.exchange(MEMBERS_ME_PATH, HttpMethod.DELETE, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> getMe(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return restTemplate.exchange(MEMBERS_ME_PATH, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> postRefresh(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=" + refreshToken);
        return restTemplate.exchange(REFRESH_PATH, HttpMethod.POST, new HttpEntity<>(headers), String.class);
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

    private Member saveAdmin(String providerId, String email, String name) {
        return memberRepository.save(Member.adminBuilder()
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
        SeatGrade grade = seatGradeRepository.save(SeatGrade.builder()
                .scheduleId(scheduleId)
                .name(gradeName)
                .price(price)
                .build());
        return seatRepository.save(Seat.builder()
                .scheduleId(scheduleId)
                .seatGradeId(grade.getId())
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .build());
    }
}
