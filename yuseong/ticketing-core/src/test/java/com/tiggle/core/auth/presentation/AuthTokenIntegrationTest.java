package com.tiggle.core.auth.presentation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.auth.infrastructure.JwtProperties;
import com.tiggle.core.auth.infrastructure.JwtTokenProvider;
import com.tiggle.core.auth.infrastructure.RefreshTokenCookieManager;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import javax.crypto.SecretKey;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthTokenIntegrationTest {

    private static final String REFRESH_PATH = "/api/v1/auth/token/refresh";
    private static final String LOGOUT_PATH = "/api/v1/auth/logout";

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private AuthTokenService authTokenService;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("유효한 Refresh Token 쿠키로 재발급 시 새 Access Token JSON과 회전된 Refresh Token HttpOnly 쿠키를 반환한다")
    void refreshesTokensAndRotatesRefreshCookie() throws Exception {
        Member member = saveBuyer("refresh-1", "refresh1@tiggle.dev", "재발급회원");
        IssuedTokenPair initialPair = authTokenService.issueTokens(member.getId());

        ResponseEntity<String> response = postRefresh(initialPair.refreshToken().token());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        String newAccessToken = body.path("accessToken").asText();
        assertThat(newAccessToken).isNotBlank();
        assertThat(body.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(body.path("expiresIn").asLong())
                .isEqualTo(jwtProperties.accessTokenTtl().toSeconds());

        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .isNotNull()
                .contains(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=")
                .contains("HttpOnly")
                .contains("Path=" + RefreshTokenCookieManager.REFRESH_TOKEN_COOKIE_PATH)
                .contains("SameSite=" + RefreshTokenCookieManager.SAME_SITE_LAX);

        String rotatedRefreshToken = extractCookieValue(setCookie);
        assertThat(rotatedRefreshToken)
                .isNotBlank()
                .isNotEqualTo(initialPair.refreshToken().token());

        ResponseEntity<String> meResponse = getWithBearerToken("/api/v1/members/me", newAccessToken);
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(meResponse.getBody()).path("id").asLong())
                .isEqualTo(member.getId());
    }

    @Test
    @DisplayName("만료되거나 유효하지 않은 Authorization Bearer 헤더가 함께 전달되어도 토큰 재발급은 정상 성공한다")
    void refreshesTokensEvenWhenInvalidBearerHeaderIsPresent() throws Exception {
        Member member = saveBuyer("refresh-expired-header", "refresh-expired@tiggle.dev", "만료헤더회원");
        IssuedTokenPair initialPair = authTokenService.issueTokens(member.getId());

        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer expired-or-invalid-access-token");
        headers.add(
                HttpHeaders.COOKIE,
                RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME
                        + "="
                        + initialPair.refreshToken().token());

        ResponseEntity<String> response =
                restTemplate.exchange(REFRESH_PATH, HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = objectMapper.readTree(response.getBody());
        String newAccessToken = body.path("accessToken").asText();
        assertThat(newAccessToken).isNotBlank();
        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
                .isNotNull()
                .contains(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=");
    }

    @Test
    @DisplayName("이미 회전되어 사용된 이전 Refresh Token을 재사용하면 401과 만료 쿠키를 반환하고 해당 사용자의 모든 세션을 무효화한다")
    void detectsRefreshTokenReuseAndInvalidatesAllUserSessions() throws Exception {
        Member member = saveBuyer("reuse-1", "reuse1@tiggle.dev", "재사용회원");
        IssuedTokenPair deviceA = authTokenService.issueTokens(member.getId());
        IssuedTokenPair deviceB = authTokenService.issueTokens(member.getId());

        ResponseEntity<String> firstRefresh = postRefresh(deviceA.refreshToken().token());
        assertThat(firstRefresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        String rotatedAccessToken = objectMapper
                .readTree(firstRefresh.getBody())
                .path("accessToken")
                .asText();
        String rotatedDeviceAToken =
                extractCookieValue(firstRefresh.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

        ResponseEntity<String> reuseResponse =
                postRefresh(deviceA.refreshToken().token());
        assertProblemDetail(reuseResponse, HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_REUSED", REFRESH_PATH);
        assertExpiredRefreshCookie(reuseResponse);

        // 재사용 탐지 직전 발급된 Access Token도 auth:revoked-before:{memberId}에 의해 즉시 차단되어야 합니다.
        ResponseEntity<String> revokedAccessAttempt = getWithBearerToken("/api/v1/members/me", rotatedAccessToken);
        assertProblemDetail(revokedAccessAttempt, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");

        ResponseEntity<String> rotatedAttempt = postRefresh(rotatedDeviceAToken);
        assertProblemDetail(rotatedAttempt, HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_NOT_FOUND", REFRESH_PATH);
        assertExpiredRefreshCookie(rotatedAttempt);

        ResponseEntity<String> deviceBAttempt =
                postRefresh(deviceB.refreshToken().token());
        assertProblemDetail(deviceBAttempt, HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_NOT_FOUND", REFRESH_PATH);
        assertExpiredRefreshCookie(deviceBAttempt);

        // 재사용 탐지 이후 새 로그인으로 발급된 Access Token은 정상 통과해야 합니다.
        IssuedTokenPair reLoggedInPair = authTokenService.issueTokens(member.getId());
        ResponseEntity<String> newLoginMeResponse = getWithBearerToken(
                "/api/v1/members/me", reLoggedInPair.accessToken().token());
        assertThat(newLoginMeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("같은 초 안에서 재사용 탐지 이전에 발급된 Access Token은 차단되고 이후 재로그인 Access Token은 통과하며 revoked-before 키는 유지된다")
    void distinguishesAccessTokensWithinSameSecondUsingMillisecondPrecision() throws Exception {
        Member member = saveBuyer("reuse-millis", "reuse-millis@tiggle.dev", "밀리초회원");
        Instant baseSecond = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant stolenIssuedAt = baseSecond.plusMillis(200);
        Instant revokedBeforeAt = baseSecond.plusMillis(500);
        Instant reLoginIssuedAt = baseSecond.plusMillis(700);

        IssuedToken stolenAccessToken = new JwtTokenProvider(jwtProperties, Clock.fixed(stolenIssuedAt, ZoneOffset.UTC))
                .issueAccessToken(member.getId());
        IssuedToken reLoginAccessToken = new JwtTokenProvider(
                        jwtProperties, Clock.fixed(reLoginIssuedAt, ZoneOffset.UTC))
                .issueAccessToken(member.getId());

        String revokedBeforeKey = "auth:revoked-before:" + member.getId();
        stringRedisTemplate
                .opsForValue()
                .set(revokedBeforeKey, String.valueOf(revokedBeforeAt.toEpochMilli()), Duration.ofMinutes(10));

        ResponseEntity<String> stolenAttempt = getWithBearerToken("/api/v1/members/me", stolenAccessToken.token());
        assertProblemDetail(stolenAttempt, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");

        ResponseEntity<String> reLoginAttempt = getWithBearerToken("/api/v1/members/me", reLoginAccessToken.token());
        assertThat(reLoginAttempt.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stringRedisTemplate.opsForValue().get(revokedBeforeKey))
                .isEqualTo(String.valueOf(revokedBeforeAt.toEpochMilli()));
    }

    @Test
    @DisplayName("Refresh Token 쿠키 없이 재발급을 요청하면 401 AUTH_AUTHENTICATION_REQUIRED와 만료 쿠키를 반환한다")
    void returns401AndExpiredCookieWhenRefreshCookieIsMissing() throws Exception {
        ResponseEntity<String> response = postRefresh(null);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED", REFRESH_PATH);
        assertExpiredRefreshCookie(response);
    }

    @Test
    @DisplayName("만료된 Refresh Token 쿠키로 재발급을 요청하면 401 AUTH_EXPIRED_TOKEN과 만료 쿠키를 반환한다")
    void returns401AndExpiredCookieWhenRefreshTokenIsExpired() throws Exception {
        Member member = saveBuyer("expired-rt", "expired-rt@tiggle.dev", "만료회원");
        String expiredRefreshToken = createExpiredRefreshToken(member.getId());

        ResponseEntity<String> response = postRefresh(expiredRefreshToken);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_EXPIRED_TOKEN", REFRESH_PATH);
        assertExpiredRefreshCookie(response);
    }

    @Test
    @DisplayName("변조된 Refresh Token 쿠키로 재발급을 요청하면 401 AUTH_INVALID_TOKEN과 만료 쿠키를 반환한다")
    void returns401AndExpiredCookieWhenRefreshTokenIsTampered() throws Exception {
        Member member = saveBuyer("tampered-rt", "tampered-rt@tiggle.dev", "변조회원");
        IssuedTokenPair pair = authTokenService.issueTokens(member.getId());

        ResponseEntity<String> response = postRefresh(pair.refreshToken().token() + "tampered");

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", REFRESH_PATH);
        assertExpiredRefreshCookie(response);
    }

    @Test
    @DisplayName("탈퇴한 회원의 Refresh Token으로 재발급을 요청하면 401 AUTH_INVALID_TOKEN과 만료 쿠키를 반환하고 세션을 삭제한다")
    void returns401AndDeletesSessionsWhenMemberIsWithdrawn() throws Exception {
        Member member = saveBuyer("withdrawn-rt", "withdrawn-rt@tiggle.dev", "탈퇴회원");
        IssuedTokenPair pair = authTokenService.issueTokens(member.getId());
        member.withdraw(Instant.now());
        memberRepository.save(member);

        ResponseEntity<String> response = postRefresh(pair.refreshToken().token());

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", REFRESH_PATH);
        assertExpiredRefreshCookie(response);
        assertThat(stringRedisTemplate
                        .opsForValue()
                        .get("auth:rt:" + pair.refreshToken().jti()))
                .isNull();
    }

    @Test
    @DisplayName("유효한 Access Token과 Refresh Token 쿠키로 로그아웃하면 204와 만료 쿠키를 반환하고 두 토큰이 즉시 무효화된다")
    void logsOutAndInvalidatesAccessTokenAndRefreshSession() throws Exception {
        Member member = saveBuyer("logout-1", "logout1@tiggle.dev", "로그아웃회원");
        IssuedTokenPair pair = authTokenService.issueTokens(member.getId());

        ResponseEntity<String> logoutResponse =
                postLogout(pair.accessToken().token(), pair.refreshToken().token());

        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertExpiredRefreshCookie(logoutResponse);

        ResponseEntity<String> meResponse =
                getWithBearerToken("/api/v1/members/me", pair.accessToken().token());
        assertProblemDetail(meResponse, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");

        ResponseEntity<String> refreshResponse = postRefresh(pair.refreshToken().token());
        assertProblemDetail(refreshResponse, HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_NOT_FOUND", REFRESH_PATH);
    }

    @Test
    @DisplayName("인증 없이 로그아웃을 요청하면 401 AUTH_AUTHENTICATION_REQUIRED ProblemDetail을 반환한다")
    void returns401WhenLogoutWithoutAccessToken() throws Exception {
        ResponseEntity<String> response = postLogout(null, null);

        assertProblemDetail(response, HttpStatus.UNAUTHORIZED, "AUTH_AUTHENTICATION_REQUIRED", LOGOUT_PATH);
    }

    @Test
    @DisplayName("로그아웃 시 Refresh 쿠키가 없거나 타인 소유여도 204로 정상 처리하며 타인 세션은 유지한다")
    void completesLogoutIdempotentlyAndProtectsOtherMembersRefreshSession() throws Exception {
        Member memberA = saveBuyer("logout-a", "logout-a@tiggle.dev", "회원A");
        Member memberB = saveBuyer("logout-b", "logout-b@tiggle.dev", "회원B");
        IssuedTokenPair pairA = authTokenService.issueTokens(memberA.getId());
        IssuedTokenPair pairB = authTokenService.issueTokens(memberB.getId());

        ResponseEntity<String> logoutWithOtherCookie =
                postLogout(pairA.accessToken().token(), pairB.refreshToken().token());

        assertThat(logoutWithOtherCookie.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertExpiredRefreshCookie(logoutWithOtherCookie);

        ResponseEntity<String> memberAMe =
                getWithBearerToken("/api/v1/members/me", pairA.accessToken().token());
        assertProblemDetail(memberAMe, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_TOKEN", "/api/v1/members/me");

        ResponseEntity<String> memberBRefresh = postRefresh(pairB.refreshToken().token());
        assertThat(memberBRefresh.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private Member saveBuyer(String providerId, String email, String name) {
        return memberRepository.save(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(email)
                .name(name)
                .build());
    }

    private ResponseEntity<String> postRefresh(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        if (refreshToken != null) {
            headers.add(HttpHeaders.COOKIE, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=" + refreshToken);
        }
        return restTemplate.exchange(REFRESH_PATH, HttpMethod.POST, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> postLogout(String accessToken, String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        if (refreshToken != null) {
            headers.add(HttpHeaders.COOKIE, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=" + refreshToken);
        }
        return restTemplate.exchange(LOGOUT_PATH, HttpMethod.POST, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> getWithBearerToken(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private String createExpiredRefreshToken(Long memberId) {
        SecretKey secretKey = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        Instant issuedAt = Instant.now().minusSeconds(1200);
        Instant expiredAt = Instant.now().minusSeconds(60);
        return Jwts.builder()
                .subject(String.valueOf(memberId))
                .id(UUID.randomUUID().toString())
                .claim("typ", TokenType.REFRESH.name())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiredAt))
                .signWith(secretKey)
                .compact();
    }

    private String extractCookieValue(String setCookieHeader) {
        assertThat(setCookieHeader).isNotNull();
        String firstSegment = setCookieHeader.split(";", 2)[0];
        String prefix = RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=";
        assertThat(firstSegment).startsWith(prefix);
        return firstSegment.substring(prefix.length());
    }

    private void assertExpiredRefreshCookie(ResponseEntity<String> response) {
        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .isNotNull()
                .contains(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=")
                .contains("Max-Age=0")
                .contains("HttpOnly")
                .contains("Path=" + RefreshTokenCookieManager.REFRESH_TOKEN_COOKIE_PATH);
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
}
