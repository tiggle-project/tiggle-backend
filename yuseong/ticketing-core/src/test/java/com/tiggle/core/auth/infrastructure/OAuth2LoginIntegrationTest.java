package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.DefaultResponseErrorHandler;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OAuth2LoginIntegrationTest {

    private static final AtomicReference<String> USER_INFO_RESPONSE = new AtomicReference<>();
    private static HttpServer fakeGoogleServer;

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private RestTemplate noRedirectRestTemplate;

    @DynamicPropertySource
    static void registerOAuth2ProviderProperties(DynamicPropertyRegistry registry) throws IOException {
        ensureFakeGoogleServerStarted();
        String baseUrl = "http://127.0.0.1:" + fakeGoogleServer.getAddress().getPort();
        registry.add("spring.security.oauth2.client.provider.google.authorization-uri", () -> baseUrl + "/authorize");
        registry.add("spring.security.oauth2.client.provider.google.token-uri", () -> baseUrl + "/token");
        registry.add("spring.security.oauth2.client.provider.google.user-info-uri", () -> baseUrl + "/userinfo");
        registry.add("spring.security.oauth2.client.provider.google.user-name-attribute", () -> "sub");
    }

    @AfterAll
    static void stopFakeGoogleServer() {
        if (fakeGoogleServer != null) {
            fakeGoogleServer.stop(0);
            fakeGoogleServer = null;
        }
    }

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
        USER_INFO_RESPONSE.set("""
                {"sub":"google-new-1","email":"newbuyer@tiggle.dev","name":"신규구매자"}
                """);
        noRedirectRestTemplate = createNoRedirectRestTemplate();
    }

    @Test
    @DisplayName("신규 사용자가 Google OAuth2 로그인에 성공하면 BUYER로 가입되고 Refresh 쿠키와 함께 302 리다이렉트되며 재발급 후 내 정보를 조회할 수 있다")
    void newUserRegistersAsBuyerAndRedirectsWithRefreshCookieAndCanRefreshAndAccessMe() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();
        String redisKey =
                RedisOAuth2AuthorizationRequestRepository.KEY_PREFIX + start.bindingToken() + ":" + start.state();
        assertThat(stringRedisTemplate.hasKey(redisKey)).isTrue();

        ResponseEntity<String> callbackResponse =
                completeOAuth2Callback("valid-auth-code", start.state(), start.bindingToken());

        assertThat(callbackResponse.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(callbackResponse.getHeaders().getLocation())
                .isEqualTo(URI.create("http://localhost:3000/oauth2/callback"));
        assertThat(stringRedisTemplate.hasKey(redisKey)).isFalse();

        List<String> setCookies = callbackResponse.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).isNotNull();
        String expiredBindingCookie =
                findSetCookie(setCookies, RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME);
        assertThat(expiredBindingCookie)
                .contains("Max-Age=0")
                .contains("HttpOnly")
                .contains("Path=/login/oauth2/code")
                .contains("SameSite=Lax");

        String refreshCookie = findSetCookie(setCookies, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(refreshCookie).contains("refresh_token=");
        assertThat(refreshCookie).contains("HttpOnly");
        assertThat(refreshCookie).contains("Path=/api/v1/auth");
        assertThat(refreshCookie).contains("SameSite=Lax");

        List<Member> members = memberRepository.findAll();
        assertThat(members).hasSize(1);
        Member saved = members.getFirst();
        assertThat(saved.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(saved.getProviderId()).isEqualTo("google-new-1");
        assertThat(saved.getEmail()).isEqualTo("newbuyer@tiggle.dev");
        assertThat(saved.getName()).isEqualTo("신규구매자");
        assertThat(saved.getRole()).isEqualTo(Role.BUYER);
        assertThat(saved.getStatus()).isEqualTo(MemberStatus.ACTIVE);

        String refreshTokenValue =
                extractCookieValue(refreshCookie, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        String accessToken = refreshAndExtractAccessToken(refreshTokenValue);

        ResponseEntity<String> meResponse = getWithBearerToken("/api/v1/members/me", accessToken);
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode meBody = objectMapper.readTree(meResponse.getBody());
        assertThat(meBody.path("id").asLong()).isEqualTo(saved.getId());
        assertThat(meBody.path("name").asText()).isEqualTo("신규구매자");
        assertThat(meBody.path("email").asText()).isEqualTo("newbuyer@tiggle.dev");
        assertThat(meBody.path("role").asText()).isEqualTo(Role.BUYER.name());
    }

    @Test
    @DisplayName("기존 활성 회원이 다시 로그인하면 회원을 중복 생성하지 않고 기존 프로필을 유지한 채 리다이렉트된다")
    void existingActiveMemberReLoginPreservesProfileWithoutDuplication() throws Exception {
        Member existing = memberRepository.save(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-existing-1")
                .email("original@tiggle.dev")
                .name("기존이름")
                .build());
        USER_INFO_RESPONSE.set("""
                {"sub":"google-existing-1","email":"updated@tiggle.dev","name":"변경된이름"}
                """);

        AuthorizationStart start = startOAuth2Authorization();
        ResponseEntity<String> callbackResponse =
                completeOAuth2Callback("existing-code", start.state(), start.bindingToken());

        assertThat(callbackResponse.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(callbackResponse.getHeaders().getLocation())
                .isEqualTo(URI.create("http://localhost:3000/oauth2/callback"));
        assertThat(memberRepository.count()).isEqualTo(1L);

        List<String> setCookies = callbackResponse.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).isNotNull();
        String refreshCookie = findSetCookie(setCookies, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        String refreshTokenValue =
                extractCookieValue(refreshCookie, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        String accessToken = refreshAndExtractAccessToken(refreshTokenValue);

        ResponseEntity<String> meResponse = getWithBearerToken("/api/v1/members/me", accessToken);
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode meBody = objectMapper.readTree(meResponse.getBody());
        assertThat(meBody.path("id").asLong()).isEqualTo(existing.getId());
        assertThat(meBody.path("email").asText()).isEqualTo("original@tiggle.dev");
        assertThat(meBody.path("name").asText()).isEqualTo("기존이름");
    }

    @Test
    @DisplayName("탈퇴한 소셜 계정으로 다시 로그인하면 기존 탈퇴 이력을 유지한 채 새 BUYER 계정으로 재가입된다")
    void withdrawnMemberReLoginCreatesNewBuyerAccountPreservingHistory() throws Exception {
        Member withdrawn = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-withdrawn-1")
                .email("old@tiggle.dev")
                .name("탈퇴회원")
                .build();
        withdrawn.withdraw(Instant.parse("2026-12-01T00:00:00Z"));
        withdrawn = memberRepository.save(withdrawn);

        USER_INFO_RESPONSE.set("""
                {"sub":"google-withdrawn-1","email":"rejoined@tiggle.dev","name":"재가입회원"}
                """);

        AuthorizationStart start = startOAuth2Authorization();
        ResponseEntity<String> callbackResponse =
                completeOAuth2Callback("rejoin-code", start.state(), start.bindingToken());

        assertThat(callbackResponse.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(callbackResponse.getHeaders().getLocation())
                .isEqualTo(URI.create("http://localhost:3000/oauth2/callback"));
        assertThat(memberRepository.count()).isEqualTo(2L);

        Member activeMember = memberRepository
                .findByProviderAndProviderIdAndStatus(SocialProvider.GOOGLE, "google-withdrawn-1", MemberStatus.ACTIVE)
                .orElseThrow();
        assertThat(activeMember.getId()).isNotEqualTo(withdrawn.getId());
        assertThat(activeMember.getRole()).isEqualTo(Role.BUYER);
        assertThat(activeMember.getEmail()).isEqualTo("rejoined@tiggle.dev");
        assertThat(activeMember.getName()).isEqualTo("재가입회원");
        assertThat(memberRepository.findById(withdrawn.getId()).orElseThrow().getStatus())
                .isEqualTo(MemberStatus.WITHDRAWN);
    }

    @Test
    @DisplayName("잘못된 state 파라미터로 콜백을 호출하면 401 AUTH_OAUTH2_AUTHENTICATION_FAILED ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenStateIsInvalid() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();
        ResponseEntity<String> response =
                completeOAuth2Callback("some-code", "non-existent-state", start.bindingToken());

        assertOAuth2FailureProblemDetail(response);
    }

    @Test
    @DisplayName("바인딩 쿠키 없이 콜백을 호출하면 Login CSRF로 간주해 401 ProblemDetail로 차단한다")
    void returns401ProblemDetailWhenBindingCookieIsMissing() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();

        ResponseEntity<String> response = completeOAuth2Callback("valid-code", start.state(), null);

        assertOAuth2FailureProblemDetail(response);
        assertThat(memberRepository.count()).isZero();
    }

    @Test
    @DisplayName("다른 브라우저의 바인딩 쿠키로 콜백을 호출하면 Login CSRF로 간주해 401 ProblemDetail로 차단한다")
    void returns401ProblemDetailWhenBindingCookieDoesNotMatch() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();

        ResponseEntity<String> response = completeOAuth2Callback("valid-code", start.state(), "forged-binding-token");

        assertOAuth2FailureProblemDetail(response);
        assertThat(memberRepository.count()).isZero();
    }

    @Test
    @DisplayName("사용자가 소셜 로그인 동의를 취소하면 401 AUTH_OAUTH2_AUTHENTICATION_FAILED ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenUserCancelsAuthorization() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();
        URI callbackUri = UriComponentsBuilder.fromUriString(baseUrl() + "/login/oauth2/code/google")
                .queryParam("error", "access_denied")
                .queryParam("state", start.state())
                .build()
                .encode()
                .toUri();
        HttpHeaders headers = new HttpHeaders();
        headers.add(
                HttpHeaders.COOKIE,
                RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME + "=" + start.bindingToken());

        ResponseEntity<String> response =
                noRedirectRestTemplate.exchange(callbackUri, HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertOAuth2FailureProblemDetail(response);
    }

    @Test
    @DisplayName("소셜 제공자 응답에 필수 속성(email)이 누락되면 401 ProblemDetail을 반환하고 회원을 생성하지 않는다")
    void returns401ProblemDetailWhenRequiredAttributeIsMissing() throws Exception {
        USER_INFO_RESPONSE.set("""
                {"sub":"google-no-email","name":"이메일없음"}
                """);
        AuthorizationStart start = startOAuth2Authorization();

        ResponseEntity<String> response =
                completeOAuth2Callback("missing-email-code", start.state(), start.bindingToken());

        assertOAuth2FailureProblemDetail(response);
        assertThat(memberRepository.count()).isZero();
    }

    @Test
    @DisplayName("이미 소비된 state로 콜백을 재요청하면 401 AUTH_OAUTH2_AUTHENTICATION_FAILED ProblemDetail을 반환한다")
    void returns401ProblemDetailWhenStateIsReplayed() throws Exception {
        AuthorizationStart start = startOAuth2Authorization();
        ResponseEntity<String> firstResponse =
                completeOAuth2Callback("valid-code", start.state(), start.bindingToken());
        assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.FOUND);

        ResponseEntity<String> replayedResponse =
                completeOAuth2Callback("valid-code", start.state(), start.bindingToken());

        assertOAuth2FailureProblemDetail(replayedResponse);
    }

    @Test
    @DisplayName("로그인 A 시작 후 로그인 B로 바인딩 쿠키가 갱신된 상태에서 지연된 콜백 A가 실패해도 바인딩 쿠키를 만료시키지 않고 콜백 B가 성공한다")
    void preservesNewerBindingCookieWhenDelayedOlderCallbackFails() throws Exception {
        AuthorizationStart loginA = startOAuth2Authorization();
        AuthorizationStart loginB = startOAuth2Authorization();

        ResponseEntity<String> delayedCallbackA =
                completeOAuth2Callback("delayed-code-a", loginA.state(), loginB.bindingToken());

        assertOAuth2FailureProblemDetail(delayedCallbackA);
        List<String> failedSetCookies = delayedCallbackA.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(failedSetCookies == null ? List.<String>of() : failedSetCookies)
                .noneMatch(header ->
                        header.startsWith(RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME + "="));

        ResponseEntity<String> callbackB =
                completeOAuth2Callback("valid-code-b", loginB.state(), loginB.bindingToken());
        assertThat(callbackB.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(callbackB.getHeaders().getLocation()).isEqualTo(URI.create("http://localhost:3000/oauth2/callback"));
    }

    private AuthorizationStart startOAuth2Authorization() {
        ResponseEntity<String> response =
                noRedirectRestTemplate.getForEntity(baseUrl() + "/oauth2/authorization/google", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        URI location = response.getHeaders().getLocation();
        assertThat(location).isNotNull();

        var queryParams = UriComponentsBuilder.fromUri(location).build().getQueryParams();
        String rawState = queryParams.getFirst("state");
        String scope = queryParams.getFirst("scope");
        assertThat(rawState).isNotBlank();
        assertThat(scope).contains("profile").contains("email").doesNotContain("openid");

        List<String> setCookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(setCookies).isNotNull();
        String bindingCookieHeader =
                findSetCookie(setCookies, RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME);
        assertThat(bindingCookieHeader)
                .contains("HttpOnly")
                .contains("Path=/login/oauth2/code")
                .contains("SameSite=Lax");
        String bindingToken =
                extractCookieValue(bindingCookieHeader, RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME);
        assertThat(bindingToken).isNotBlank();

        return new AuthorizationStart(URLDecoder.decode(rawState, StandardCharsets.UTF_8), bindingToken);
    }

    private ResponseEntity<String> completeOAuth2Callback(String code, String state, String bindingToken) {
        URI callbackUri = UriComponentsBuilder.fromUriString(baseUrl() + "/login/oauth2/code/google")
                .queryParam("code", code)
                .queryParam("state", state)
                .build()
                .encode()
                .toUri();
        HttpHeaders headers = new HttpHeaders();
        if (bindingToken != null) {
            headers.add(
                    HttpHeaders.COOKIE,
                    RedisOAuth2AuthorizationRequestRepository.BINDING_COOKIE_NAME + "=" + bindingToken);
        }
        return noRedirectRestTemplate.exchange(callbackUri, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private String findSetCookie(List<String> setCookies, String cookieName) {
        return setCookies.stream()
                .filter(header -> header.startsWith(cookieName + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Set-Cookie header not found: " + cookieName));
    }

    private String extractCookieValue(String setCookieHeader, String cookieName) {
        String prefix = cookieName + "=";
        int endIndex = setCookieHeader.indexOf(';');
        if (endIndex < 0) {
            return setCookieHeader.substring(prefix.length());
        }
        return setCookieHeader.substring(prefix.length(), endIndex);
    }

    private record AuthorizationStart(String state, String bindingToken) {}

    private String refreshAndExtractAccessToken(String refreshTokenValue) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=" + refreshTokenValue);
        ResponseEntity<String> refreshResponse = noRedirectRestTemplate.exchange(
                baseUrl() + "/api/v1/auth/token/refresh", HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(refreshResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode tokenBody = objectMapper.readTree(refreshResponse.getBody());
        String accessToken = tokenBody.path("accessToken").asText();
        assertThat(accessToken).isNotBlank();
        assertThat(tokenBody.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(tokenBody.path("expiresIn").asLong()).isEqualTo(600L);
        return accessToken;
    }

    private ResponseEntity<String> getWithBearerToken(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return noRedirectRestTemplate.exchange(
                baseUrl() + path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private void assertOAuth2FailureProblemDetail(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();

        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.path("status").asInt()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
        assertThat(body.path("code").asText()).isEqualTo("AUTH_OAUTH2_AUTHENTICATION_FAILED");
        assertThat(body.path("instance").asText()).isEqualTo("/login/oauth2/code/google");
        assertThat(body.path("timestamp").asText()).isNotBlank();
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private static RestTemplate createNoRedirectRestTemplate() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        RestTemplate restTemplate = new RestTemplate(requestFactory);
        restTemplate.setErrorHandler(new DefaultResponseErrorHandler() {
            @Override
            public boolean hasError(ClientHttpResponse response) {
                return false;
            }
        });
        return restTemplate;
    }

    private static synchronized void ensureFakeGoogleServerStarted() throws IOException {
        if (fakeGoogleServer != null) {
            return;
        }
        fakeGoogleServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeGoogleServer.createContext("/token", OAuth2LoginIntegrationTest::handleTokenRequest);
        fakeGoogleServer.createContext("/userinfo", OAuth2LoginIntegrationTest::handleUserInfoRequest);
        fakeGoogleServer.start();
    }

    private static void handleTokenRequest(HttpExchange exchange) throws IOException {
        byte[] body = """
                {"access_token":"fake-google-access-token","token_type":"Bearer","expires_in":3600,"scope":"profile email"}
                """.getBytes(StandardCharsets.UTF_8);
        writeJsonResponse(exchange, 200, body);
    }

    private static void handleUserInfoRequest(HttpExchange exchange) throws IOException {
        byte[] body = USER_INFO_RESPONSE.get().getBytes(StandardCharsets.UTF_8);
        writeJsonResponse(exchange, 200, body);
    }

    private static void writeJsonResponse(HttpExchange exchange, int statusCode, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }
}
