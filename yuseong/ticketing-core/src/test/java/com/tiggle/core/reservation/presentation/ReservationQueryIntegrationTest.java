package com.tiggle.core.reservation.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
class ReservationQueryIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        reservationRepository.deleteAllInBatch();
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("내 예약 목록은 본인 예약만 최신순(createdAt DESC, id DESC)으로 반환하고 N+1 지연 로딩 없이 좌석 수를 일괄 집계한다")
    void returnsOnlyOwnReservationsInLatestOrderWithoutNPlusOne() throws Exception {
        Member buyerA = saveBuyer("buyer-q-1", "buyer-q-1@tiggle.dev", "구매자A");
        Member buyerB = saveBuyer("buyer-q-2", "buyer-q-2@tiggle.dev", "구매자B");
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(3600);

        Reservation r1 = saveReservation(buyerA.getId(), 101L, base, 1);
        Reservation r2 = saveReservation(buyerA.getId(), 102L, base.plusSeconds(60), 2);
        r2.confirm(base.plusSeconds(120));
        r2 = reservationRepository.save(r2);

        Reservation r3 = saveReservation(buyerA.getId(), 103L, base.plusSeconds(120), 3);
        r3.cancel(base.plusSeconds(180));
        r3 = reservationRepository.save(r3);

        // 같은 createdAt을 가진 두 예약의 동률 정렬(id DESC)을 함께 검증합니다.
        Reservation r4SameTimeOlderId = saveReservation(buyerA.getId(), 104L, base.plusSeconds(180), 2);
        Reservation r5SameTimeNewerId = saveReservation(buyerA.getId(), 105L, base.plusSeconds(180), 1);

        updateCreatedAt(r1.getId(), base);
        updateCreatedAt(r2.getId(), base.plusSeconds(60));
        updateCreatedAt(r3.getId(), base.plusSeconds(120));
        updateCreatedAt(r4SameTimeOlderId.getId(), base.plusSeconds(180));
        updateCreatedAt(r5SameTimeNewerId.getId(), base.plusSeconds(180));

        // 타인의 예약은 목록에 절대 섞이지 않아야 합니다.
        saveReservation(buyerB.getId(), 201L, base.plusSeconds(240), 2);
        saveReservation(buyerB.getId(), 202L, base.plusSeconds(300), 1);

        String buyerAToken = issueAccessToken(buyerA);

        Statistics statistics =
                entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean previousEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        ResponseEntity<String> response;
        long collectionLoadCount;
        long prepareStatementCount;
        try {
            response = get("/api/v1/reservations?page=0&size=20", buyerAToken);
            collectionLoadCount = statistics.getCollectionLoadCount();
            prepareStatementCount = statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(previousEnabled);
        }

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("page").asInt()).isEqualTo(0);
        assertThat(json.path("size").asInt()).isEqualTo(20);
        assertThat(json.path("totalElements").asLong()).isEqualTo(5L);
        assertThat(json.path("totalPages").asInt()).isEqualTo(1);
        assertThat(json.path("hasNext").asBoolean()).isFalse();

        JsonNode items = json.path("items");
        assertThat(items).hasSize(5);
        assertThat(items.get(0).path("id").asLong()).isEqualTo(r5SameTimeNewerId.getId());
        assertThat(items.get(1).path("id").asLong()).isEqualTo(r4SameTimeOlderId.getId());
        assertThat(items.get(2).path("id").asLong()).isEqualTo(r3.getId());
        assertThat(items.get(3).path("id").asLong()).isEqualTo(r2.getId());
        assertThat(items.get(4).path("id").asLong()).isEqualTo(r1.getId());

        assertThat(items.get(0).path("seatCount").asLong()).isEqualTo(1L);
        assertThat(items.get(0).has("seats")).isFalse();
        assertThat(items.get(0).has("memberId")).isFalse();
        assertThat(items.get(0).has("updatedAt")).isFalse();
        assertThat(items.get(0).path("confirmedAt").isNull()).isTrue();
        assertThat(items.get(0).path("expiredAt").isNull()).isTrue();
        assertThat(items.get(0).path("canceledAt").isNull()).isTrue();

        assertThat(items.get(2).path("status").asText()).isEqualTo("CANCELED");
        assertThat(items.get(2).path("seatCount").asLong()).isEqualTo(3L);
        assertThat(items.get(2).path("totalAmount").asLong()).isEqualTo(450000L);
        assertThat(Instant.parse(items.get(2).path("canceledAt").asText())).isEqualTo(base.plusSeconds(180));

        assertThat(items.get(3).path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(items.get(3).path("seatCount").asLong()).isEqualTo(2L);
        assertThat(Instant.parse(items.get(3).path("confirmedAt").asText())).isEqualTo(base.plusSeconds(120));

        // 5건 목록 조회에서 컬렉션 지연 로딩이 0건이고 전체 SQL(인증 회원 조회 + 페이지 + 카운트 + 일괄 집계)이 4회 이하인지 검증합니다.
        assertThat(collectionLoadCount).isZero();
        assertThat(prepareStatementCount).isLessThanOrEqualTo(4L);
    }

    @Test
    @DisplayName("status 필터, 페이지네이션 이동, size 상한 100 보정 및 잘못된 파라미터 400 거절이 동작한다")
    void filtersByStatusAndAppliesPaginationBounds() throws Exception {
        Member buyer = saveBuyer("buyer-q-3", "buyer-q-3@tiggle.dev", "구매자3");
        Member other = saveBuyer("buyer-q-4", "buyer-q-4@tiggle.dev", "구매자4");
        Instant base = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(3600);

        Reservation pending1 = saveReservation(buyer.getId(), 101L, base, 1);
        Reservation pending2 = saveReservation(buyer.getId(), 102L, base.plusSeconds(60), 2);
        Reservation pending3 = saveReservation(buyer.getId(), 103L, base.plusSeconds(120), 1);

        Reservation canceled = saveReservation(buyer.getId(), 104L, base.plusSeconds(180), 2);
        canceled.cancel(base.plusSeconds(200));
        canceled = reservationRepository.save(canceled);

        Reservation expired = saveReservation(buyer.getId(), 105L, base.plusSeconds(240), 1);
        expired.expire(base.plusSeconds(600));
        expired = reservationRepository.save(expired);

        updateCreatedAt(pending1.getId(), base);
        updateCreatedAt(pending2.getId(), base.plusSeconds(60));
        updateCreatedAt(pending3.getId(), base.plusSeconds(120));
        updateCreatedAt(canceled.getId(), base.plusSeconds(180));
        updateCreatedAt(expired.getId(), base.plusSeconds(240));

        saveReservation(other.getId(), 106L, base.plusSeconds(300), 1);

        String token = issueAccessToken(buyer);

        ResponseEntity<String> pendingPage0 = get("/api/v1/reservations?status=PENDING&page=0&size=2", token);
        assertThat(pendingPage0.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode pendingPage0Json = objectMapper.readTree(pendingPage0.getBody());
        assertThat(pendingPage0Json.path("totalElements").asLong()).isEqualTo(3L);
        assertThat(pendingPage0Json.path("totalPages").asInt()).isEqualTo(2);
        assertThat(pendingPage0Json.path("hasNext").asBoolean()).isTrue();
        assertThat(pendingPage0Json.path("items")).hasSize(2);
        assertThat(pendingPage0Json.path("items").get(0).path("id").asLong()).isEqualTo(pending3.getId());
        assertThat(pendingPage0Json.path("items").get(1).path("id").asLong()).isEqualTo(pending2.getId());

        ResponseEntity<String> pendingPage1 = get("/api/v1/reservations?status=PENDING&page=1&size=2", token);
        assertThat(pendingPage1.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode pendingPage1Json = objectMapper.readTree(pendingPage1.getBody());
        assertThat(pendingPage1Json.path("hasNext").asBoolean()).isFalse();
        assertThat(pendingPage1Json.path("items")).hasSize(1);
        assertThat(pendingPage1Json.path("items").get(0).path("id").asLong()).isEqualTo(pending1.getId());

        ResponseEntity<String> expiredList = get("/api/v1/reservations?status=EXPIRED", token);
        assertThat(expiredList.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode expiredJson = objectMapper.readTree(expiredList.getBody());
        assertThat(expiredJson.path("items")).hasSize(1);
        assertThat(expiredJson.path("items").get(0).path("id").asLong()).isEqualTo(expired.getId());
        assertThat(Instant.parse(
                        expiredJson.path("items").get(0).path("expiredAt").asText()))
                .isEqualTo(base.plusSeconds(600));

        ResponseEntity<String> cappedSize = get("/api/v1/reservations?page=0&size=150", token);
        assertThat(cappedSize.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(cappedSize.getBody()).path("size").asInt())
                .isEqualTo(100);

        assertProblemDetail(
                get("/api/v1/reservations?page=-1&size=20", token), HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        assertProblemDetail(
                get("/api/v1/reservations?page=0&size=0", token), HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
        assertProblemDetail(
                get("/api/v1/reservations?status=UNKNOWN", token), HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
    }

    @Test
    @DisplayName("예약 상세 조회는 스냅샷 좌석 목록을 반환하고 마감 시각이 지난 PENDING 예약도 DB 상태를 그대로 유지한다")
    void returnsReservationDetailWithSeatSnapshotsAndPreservesDbStatusAfterExpiry() throws Exception {
        Member buyer = saveBuyer("buyer-q-5", "buyer-q-5@tiggle.dev", "구매자5");
        Instant pastBase = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(1800);

        Reservation pastDuePending = reservationRepository.save(Reservation.builder()
                .memberId(buyer.getId())
                .scheduleId(501L)
                .seatSnapshots(List.of(
                        ReservationSeatSnapshot.builder()
                                .seatId(9001L)
                                .section("A")
                                .rowLabel("1")
                                .seatNumber("1")
                                .seatGradeName("VIP")
                                .price(150000)
                                .build(),
                        ReservationSeatSnapshot.builder()
                                .seatId(9002L)
                                .section("B")
                                .rowLabel("2")
                                .seatNumber("3")
                                .seatGradeName("R")
                                .price(110000)
                                .build()))
                .now(pastBase)
                .expiresAt(pastBase.plusSeconds(300))
                .build());

        String token = issueAccessToken(buyer);
        ResponseEntity<String> detailResponse = get("/api/v1/reservations/" + pastDuePending.getId(), token);

        assertThat(detailResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode json = objectMapper.readTree(detailResponse.getBody());
        assertThat(json.path("id").asLong()).isEqualTo(pastDuePending.getId());
        assertThat(json.path("scheduleId").asLong()).isEqualTo(501L);
        assertThat(json.path("status").asText()).isEqualTo("PENDING");
        assertThat(json.path("totalAmount").asLong()).isEqualTo(260000L);
        assertThat(Instant.parse(json.path("expiresAt").asText())).isEqualTo(pastBase.plusSeconds(300));
        assertThat(json.path("confirmedAt").isNull()).isTrue();
        assertThat(json.path("expiredAt").isNull()).isTrue();
        assertThat(json.path("canceledAt").isNull()).isTrue();
        assertThat(json.path("createdAt").asText()).isNotBlank();
        assertThat(json.has("memberId")).isFalse();
        assertThat(json.has("updatedAt")).isFalse();

        JsonNode seats = json.path("seats");
        assertThat(seats).hasSize(2);
        assertThat(seats.get(0).path("seatId").asLong()).isEqualTo(9001L);
        assertThat(seats.get(0).path("section").asText()).isEqualTo("A");
        assertThat(seats.get(0).path("rowLabel").asText()).isEqualTo("1");
        assertThat(seats.get(0).path("seatNumber").asText()).isEqualTo("1");
        assertThat(seats.get(0).path("seatGradeName").asText()).isEqualTo("VIP");
        assertThat(seats.get(0).path("price").asInt()).isEqualTo(150000);

        assertThat(seats.get(1).path("seatId").asLong()).isEqualTo(9002L);
        assertThat(seats.get(1).path("section").asText()).isEqualTo("B");
        assertThat(seats.get(1).path("rowLabel").asText()).isEqualTo("2");
        assertThat(seats.get(1).path("seatNumber").asText()).isEqualTo("3");
        assertThat(seats.get(1).path("seatGradeName").asText()).isEqualTo("R");
        assertThat(seats.get(1).path("price").asInt()).isEqualTo(110000);

        // 목록 조회에서도 마감 경과 PENDING 예약이 동일하게 PENDING으로 필터링되고 표시되는지 확인합니다.
        ResponseEntity<String> listResponse = get("/api/v1/reservations?status=PENDING", token);
        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode listItems = objectMapper.readTree(listResponse.getBody()).path("items");
        assertThat(listItems).hasSize(1);
        assertThat(listItems.get(0).path("status").asText()).isEqualTo("PENDING");
        assertThat(listItems.get(0).path("seatCount").asLong()).isEqualTo(2L);
    }

    @Test
    @DisplayName("타인의 예약 상세 조회는 403 Forbidden, 미존재 예약은 404 Not Found, 잘못된 경로 변수는 400 Bad Request를 반환한다")
    void rejectsForeignReservationWith403AndMissingWith404() throws Exception {
        Member owner = saveBuyer("buyer-q-6", "buyer-q-6@tiggle.dev", "소유자");
        Member stranger = saveBuyer("buyer-q-7", "buyer-q-7@tiggle.dev", "타인");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        Reservation ownersReservation = saveReservation(owner.getId(), 601L, now, 1);

        String strangerToken = issueAccessToken(stranger);
        String ownerToken = issueAccessToken(owner);

        assertProblemDetail(
                get("/api/v1/reservations/" + ownersReservation.getId(), strangerToken),
                HttpStatus.FORBIDDEN,
                "RSV_ACCESS_DENIED");
        assertProblemDetail(get("/api/v1/reservations/999999", ownerToken), HttpStatus.NOT_FOUND, "RSV_NOT_FOUND");
        assertProblemDetail(
                get("/api/v1/reservations/not-a-number", ownerToken), HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT");
    }

    @Test
    @DisplayName("비인증 사용자가 예약 목록이나 예약 상세를 호출하면 401 Unauthorized RFC 9457 응답을 반환한다")
    void returns401ForUnauthenticatedListAndDetailRequests() throws Exception {
        assertUnauthorized(get("/api/v1/reservations", null));
        assertUnauthorized(get("/api/v1/reservations/1", null));
    }

    private void assertUnauthorized(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.path("status").asInt()).isEqualTo(401);
        assertThat(json.path("code").asText()).isNotBlank();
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

    private ResponseEntity<String> get(String url, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        if (bearerToken != null) {
            headers.setBearerAuth(bearerToken);
        }
        return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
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

    private Reservation saveReservation(Long memberId, Long scheduleId, Instant baseTime, int seatCount) {
        List<ReservationSeatSnapshot> snapshots = IntStream.rangeClosed(1, seatCount)
                .mapToObj(index -> ReservationSeatSnapshot.builder()
                        .seatId(scheduleId * 100 + index)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber(String.valueOf(index))
                        .seatGradeName("VIP")
                        .price(150000)
                        .build())
                .toList();
        return reservationRepository.save(Reservation.builder()
                .memberId(memberId)
                .scheduleId(scheduleId)
                .seatSnapshots(snapshots)
                .now(baseTime)
                .expiresAt(baseTime.plusSeconds(300))
                .build());
    }

    private void updateCreatedAt(Long reservationId, Instant createdAt) {
        jdbcTemplate.update(
                "UPDATE reservations SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), reservationId);
    }
}
