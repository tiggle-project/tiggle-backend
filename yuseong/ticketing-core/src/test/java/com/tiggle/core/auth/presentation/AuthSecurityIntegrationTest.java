package com.tiggle.core.auth.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.auth.infrastructure.JwtProperties;
import com.tiggle.core.auth.infrastructure.JwtTokenProvider;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import({TestcontainersConfiguration.class, AuthSecurityIntegrationTest.RoleTestControllerConfig.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthSecurityIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private AccessTokenBlacklistStore blacklistStore;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
    }

    @Test
    @DisplayName("공개 경로(/actuator/health, /v3/api-docs, /swagger-ui/index.html)는 인증 없이 200 OK를 반환한다")
    void publicEndpointsAreAccessibleWithoutAuthentication() {
        assertThat(restTemplate.getForEntity("/actuator/health", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(restTemplate.getForEntity("/v3/api-docs", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(restTemplate
                        .getForEntity("/swagger-ui/index.html", String.class)
                        .getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("공개 경로는 유효하지 않은 Authorization Bearer 헤더가 포함되어도 401로 차단되지 않는다")
    void publicEndpointsAreAccessibleEvenWithInvalidBearerHeader() {
        ResponseEntity<String> response = getWithBearerToken("/actuator/health", "expired-or-invalid-token");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("유효한 Access Token으로 GET /api/v1/members/me 호출 시 200 OK와 회원 정보를 반환한다")
    void getMyInfoReturnsMemberProfileWithValidAccessToken() throws Exception {
        Member member = saveBuyer("buyer-1", "buyer1@tiggle.dev", "구매자");
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(member.getId());

        ResponseEntity<String> response = getWithBearerToken("/api/v1/members/me", accessToken.token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("id").asLong()).isEqualTo(member.getId());
        assertThat(body.path("name").asText()).isEqualTo("구매자");
        assertThat(body.path("email").asText()).isEqualTo("buyer1@tiggle.dev");
        assertThat(body.path("role").asText()).isEqualTo(Role.BUYER.name());
    }

    @Test
    @DisplayName("Access Token 없이 보호 경로에 접근하면 401 AUTH_AUTHENTICATION_REQUIRED ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenTokenIsMissing() throws Exception {
        ResponseEntity<String> response = restTemplate.getForEntity("/api/v1/members/me", String.class);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED", "/api/v1/members/me");
    }

    @Test
    @DisplayName("만료된 Access Token으로 접근하면 401 AUTH_EXPIRED_TOKEN ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenTokenIsExpired() throws Exception {
        Member member = saveBuyer("buyer-expired", "expired@tiggle.dev", "만료회원");
        String expiredToken = createExpiredAccessToken(member.getId());

        ResponseEntity<String> response = getWithBearerToken("/api/v1/members/me", expiredToken);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_EXPIRED_TOKEN", "/api/v1/members/me");
    }

    @Test
    @DisplayName("서명이 변조된 Access Token으로 접근하면 401 AUTH_INVALID_TOKEN ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenTokenSignatureIsInvalid() throws Exception {
        Member member = saveBuyer("buyer-tampered", "tampered@tiggle.dev", "변조회원");
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(member.getId());
        String tamperedToken = accessToken.token() + "tampered";

        ResponseEntity<String> response = getWithBearerToken("/api/v1/members/me", tamperedToken);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");
    }

    @Test
    @DisplayName("블랙리스트에 등록된 Access Token으로 접근하면 401 AUTH_INVALID_TOKEN ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenTokenIsBlacklisted() throws Exception {
        Member member = saveBuyer("buyer-blacklisted", "blacklisted@tiggle.dev", "로그아웃회원");
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(member.getId());
        blacklistStore.blacklist(accessToken.jti(), Duration.ofMinutes(5));

        ResponseEntity<String> response = getWithBearerToken("/api/v1/members/me", accessToken.token());

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");
    }

    @Test
    @DisplayName("탈퇴한 회원의 Access Token으로 접근하면 401 AUTH_INVALID_TOKEN ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenMemberIsWithdrawn() throws Exception {
        Member member = saveBuyer("buyer-withdrawn", "withdrawn@tiggle.dev", "탈퇴회원");
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(member.getId());
        member.withdraw(Instant.now());
        memberRepository.save(member);

        ResponseEntity<String> response = getWithBearerToken("/api/v1/members/me", accessToken.token());

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");
    }

    @Test
    @DisplayName("BUYER 권한은 organizer 및 admin 경로 접근 시 403 AUTH_ACCESS_DENIED ProblemDetail을 반환한다")
    void buyerIsForbiddenFromOrganizerAndAdminEndpoints() throws Exception {
        Member buyer = saveBuyer("buyer-role", "buyer-role@tiggle.dev", "일반회원");
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(buyer.getId());

        ResponseEntity<String> organizerResponse = getWithBearerToken("/api/v1/organizer/test", accessToken.token());
        ResponseEntity<String> adminResponse = getWithBearerToken("/api/v1/admin/test", accessToken.token());

        assertProblemDetail(organizerResponse, HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "/api/v1/organizer/test");
        assertProblemDetail(adminResponse, HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "/api/v1/admin/test");
    }

    @Test
    @DisplayName("ORGANIZER 권한은 organizer 경로는 200 OK, admin 경로는 403 AUTH_ACCESS_DENIED를 반환한다")
    void organizerCanAccessOrganizerEndpointOnly() throws Exception {
        Member organizer = saveBuyer("organizer-role", "organizer@tiggle.dev", "주최자");
        organizer.grantOrganizer();
        memberRepository.save(organizer);
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(organizer.getId());

        ResponseEntity<String> organizerResponse = getWithBearerToken("/api/v1/organizer/test", accessToken.token());
        ResponseEntity<String> adminResponse = getWithBearerToken("/api/v1/admin/test", accessToken.token());

        assertThat(organizerResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertProblemDetail(adminResponse, HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "/api/v1/admin/test");
    }

    @Test
    @DisplayName("ADMIN 권한은 admin 경로는 200 OK, organizer 경로는 403 AUTH_ACCESS_DENIED를 반환한다")
    void adminCanAccessAdminEndpointOnly() throws Exception {
        Member admin = memberRepository.save(Member.adminBuilder()
                .provider(SocialProvider.GOOGLE)
                .providerId("admin-role")
                .email("admin@tiggle.dev")
                .name("관리자")
                .build());
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(admin.getId());

        ResponseEntity<String> adminResponse = getWithBearerToken("/api/v1/admin/test", accessToken.token());
        ResponseEntity<String> organizerResponse = getWithBearerToken("/api/v1/organizer/test", accessToken.token());

        assertThat(adminResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertProblemDetail(organizerResponse, HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "/api/v1/organizer/test");
    }

    @Test
    @DisplayName("DB에서 회원 권한이 BUYER에서 ORGANIZER로 변경되면 기존 Access Token으로도 변경된 권한이 즉시 반영된다")
    void roleChangeInDatabaseTakesEffectImmediatelyForExistingAccessToken() throws Exception {
        Member member = saveBuyer("buyer-upgrade", "upgrade@tiggle.dev", "권한변경회원");
        IssuedToken existingToken = jwtTokenProvider.issueAccessToken(member.getId());

        ResponseEntity<String> beforeUpgrade = getWithBearerToken("/api/v1/organizer/test", existingToken.token());
        assertProblemDetail(beforeUpgrade, HttpStatus.FORBIDDEN, "AUTH_ACCESS_DENIED", "/api/v1/organizer/test");

        member.grantOrganizer();
        memberRepository.save(member);

        ResponseEntity<String> afterUpgrade = getWithBearerToken("/api/v1/organizer/test", existingToken.token());
        assertThat(afterUpgrade.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> meResponse = getWithBearerToken("/api/v1/members/me", existingToken.token());
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(meResponse.getBody()).path("role").asText())
                .isEqualTo(Role.ORGANIZER.name());
    }

    private Member saveBuyer(String providerId, String email, String name) {
        return memberRepository.save(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name(name)
                .build());
    }

    private ResponseEntity<String> getWithBearerToken(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private String createExpiredAccessToken(Long memberId) {
        SecretKey secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        Instant issuedAt = Instant.now().minusSeconds(1200);
        Instant expiredAt = Instant.now().minusSeconds(60);
        return Jwts.builder()
                .subject(String.valueOf(memberId))
                .id(UUID.randomUUID().toString())
                .claim("typ", TokenType.ACCESS.name())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiredAt))
                .signWith(secretKey)
                .compact();
    }

    private void assertProblemDetail(
            ResponseEntity<String> response, HttpStatus expectedStatus, String expectedCode, String expectedInstance)
            throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(expectedStatus);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
        assertThat(response.getBody()).isNotNull();

        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("status").asInt()).isEqualTo(expectedStatus.value());
        assertThat(body.path("code").asText()).isEqualTo(expectedCode);
        assertThat(body.path("instance").asText()).isEqualTo(expectedInstance);
        assertThat(body.path("title").asText()).isNotBlank();
        assertThat(body.path("detail").asText()).isNotBlank();
        assertThat(body.path("timestamp").asText()).isNotBlank();
    }

    @TestConfiguration
    static class RoleTestControllerConfig {

        @Bean
        RoleTestController roleTestController() {
            return new RoleTestController();
        }
    }

    @RestController
    static class RoleTestController {

        @GetMapping("/api/v1/organizer/test")
        Map<String, Object> organizerOnly(@AuthenticationPrincipal AuthenticatedMember member) {
            return Map.of("area", "organizer", "memberId", member.memberId());
        }

        @GetMapping("/api/v1/admin/test")
        Map<String, Object> adminOnly(@AuthenticationPrincipal AuthenticatedMember member) {
            return Map.of("area", "admin", "memberId", member.memberId());
        }
    }
}
