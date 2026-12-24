package com.tiggle.core.auth.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.infrastructure.RefreshTokenCookieManager;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import({TestcontainersConfiguration.class, MemberAdminAndWithdrawalIntegrationTest.OrganizerProbeConfig.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MemberAdminAndWithdrawalIntegrationTest {

    private static final String ORGANIZER_PROBE_PATH = "/api/v1/organizer/role-probe";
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
    private MemberService memberService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        restTemplate.getRestTemplate().setRequestFactory(new JdkClientHttpRequestFactory());
        memberRepository.deleteAll();
        Set<String> authKeys = stringRedisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            stringRedisTemplate.delete(authKeys);
        }
    }

    @Test
    @DisplayName("ADMIN이 회원에게 ORGANIZER 권한을 부여하면 기존 Access Token의 바로 다음 요청부터 ORGANIZER 권한이 적용된다")
    void grantsOrganizerRoleAndAppliesImmediatelyOnNextRequest() throws Exception {
        Member admin = saveAdmin("admin-1", "admin1@tiggle.dev", "관리자");
        Member target = saveBuyer("target-1", "target1@tiggle.dev", "일반회원");
        String adminAccessToken =
                authTokenService.issueTokens(admin.getId()).accessToken().token();
        String targetAccessToken =
                authTokenService.issueTokens(target.getId()).accessToken().token();

        ResponseEntity<String> beforeGrant = getWithBearer(ORGANIZER_PROBE_PATH, targetAccessToken);
        assertThat(beforeGrant.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> grantResponse = patchRole(target.getId(), "{\"role\":\"ORGANIZER\"}", adminAccessToken);

        assertThat(grantResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode grantBody = objectMapper.readTree(grantResponse.getBody());
        assertThat(grantBody.path("id").asLong()).isEqualTo(target.getId());
        assertThat(grantBody.path("role").asText()).isEqualTo("ORGANIZER");

        ResponseEntity<String> afterGrant = getWithBearer(ORGANIZER_PROBE_PATH, targetAccessToken);
        assertThat(afterGrant.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterGrant.getBody()).isEqualTo("organizer-ok");

        ResponseEntity<String> meResponse = getWithBearer(MEMBERS_ME_PATH, targetAccessToken);
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(meResponse.getBody()).path("role").asText())
                .isEqualTo("ORGANIZER");
    }

    @Test
    @DisplayName("ADMIN이 ORGANIZER 권한을 BUYER로 회수하면 대상 회원의 바로 다음 ORGANIZER 전용 요청이 403으로 거절된다")
    void revokesOrganizerRoleAndBlocksOrganizerEndpointImmediately() throws Exception {
        Member admin = saveAdmin("admin-2", "admin2@tiggle.dev", "관리자");
        Member target = saveOrganizer("target-2", "target2@tiggle.dev", "주최자회원");
        String adminAccessToken =
                authTokenService.issueTokens(admin.getId()).accessToken().token();
        String targetAccessToken =
                authTokenService.issueTokens(target.getId()).accessToken().token();

        ResponseEntity<String> beforeRevoke = getWithBearer(ORGANIZER_PROBE_PATH, targetAccessToken);
        assertThat(beforeRevoke.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> revokeResponse = patchRole(target.getId(), "{\"role\":\"BUYER\"}", adminAccessToken);

        assertThat(revokeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode revokeBody = objectMapper.readTree(revokeResponse.getBody());
        assertThat(revokeBody.path("id").asLong()).isEqualTo(target.getId());
        assertThat(revokeBody.path("role").asText()).isEqualTo("BUYER");

        ResponseEntity<String> afterRevoke = getWithBearer(ORGANIZER_PROBE_PATH, targetAccessToken);
        assertThat(afterRevoke.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        JsonNode errorBody = objectMapper.readTree(afterRevoke.getBody());
        assertThat(errorBody.path("code").asText()).isEqualTo("AUTH_ACCESS_DENIED");
    }

    @Test
    @DisplayName("BUYER 또는 ORGANIZER가 관리자 권한 변경 API를 호출하면 403 Forbidden으로 거절된다")
    void rejectsRoleUpdateByNonAdminMembers() throws Exception {
        Member buyer = saveBuyer("buyer-1", "buyer1@tiggle.dev", "구매자");
        Member organizer = saveOrganizer("organizer-1", "org1@tiggle.dev", "주최자");
        Member target = saveBuyer("target-3", "target3@tiggle.dev", "대상회원");
        String buyerToken =
                authTokenService.issueTokens(buyer.getId()).accessToken().token();
        String organizerToken =
                authTokenService.issueTokens(organizer.getId()).accessToken().token();

        ResponseEntity<String> buyerAttempt = patchRole(target.getId(), "{\"role\":\"ORGANIZER\"}", buyerToken);
        assertThat(buyerAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper.readTree(buyerAttempt.getBody()).path("code").asText())
                .isEqualTo("AUTH_ACCESS_DENIED");

        ResponseEntity<String> organizerAttempt = patchRole(target.getId(), "{\"role\":\"ORGANIZER\"}", organizerToken);
        assertThat(organizerAttempt.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(objectMapper
                        .readTree(organizerAttempt.getBody())
                        .path("code")
                        .asText())
                .isEqualTo("AUTH_ACCESS_DENIED");
    }

    @Test
    @DisplayName("권한 변경 요청에 ADMIN이나 null을 전달하면 400 Bad Request를 반환하고 미존재 회원은 404, 관리자 및 탈퇴 회원은 409를 반환한다")
    void rejectsInvalidRoleUpdateRequestsWithExpectedStatusCodes() throws Exception {
        Member admin = saveAdmin("admin-3", "admin3@tiggle.dev", "관리자");
        Member target = saveBuyer("target-4", "target4@tiggle.dev", "일반회원");
        Member withdrawn = saveBuyer("withdrawn-1", "withdrawn1@tiggle.dev", "탈퇴회원");
        withdrawn.withdraw(Instant.now());
        memberRepository.save(withdrawn);
        String adminToken =
                authTokenService.issueTokens(admin.getId()).accessToken().token();

        ResponseEntity<String> adminRoleInput = patchRole(target.getId(), "{\"role\":\"ADMIN\"}", adminToken);
        assertThat(adminRoleInput.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(adminRoleInput.getBody()).path("code").asText())
                .isEqualTo("COMMON_INVALID_INPUT");

        ResponseEntity<String> nullRoleInput = patchRole(target.getId(), "{}", adminToken);
        assertThat(nullRoleInput.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(nullRoleInput.getBody()).path("code").asText())
                .isEqualTo("COMMON_INVALID_INPUT");

        ResponseEntity<String> missingMember = patchRole(999999L, "{\"role\":\"ORGANIZER\"}", adminToken);
        assertThat(missingMember.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(objectMapper.readTree(missingMember.getBody()).path("code").asText())
                .isEqualTo("AUTH_MEMBER_NOT_FOUND");

        ResponseEntity<String> adminTarget = patchRole(admin.getId(), "{\"role\":\"BUYER\"}", adminToken);
        assertThat(adminTarget.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(adminTarget.getBody()).path("code").asText())
                .isEqualTo("AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED");

        ResponseEntity<String> withdrawnTarget = patchRole(withdrawn.getId(), "{\"role\":\"ORGANIZER\"}", adminToken);
        assertThat(withdrawnTarget.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(withdrawnTarget.getBody()).path("code").asText())
                .isEqualTo("AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED");
    }

    @Test
    @DisplayName("회원이 DELETE /api/v1/members/me로 탈퇴하면 WITHDRAWN으로 변경되고 만료 쿠키와 함께 모든 기존 Access 및 Refresh 토큰이 401로 차단된다")
    void withdrawsMemberAndInvalidatesAllAccessAndRefreshTokens() throws Exception {
        Member member = saveOrganizer("withdraw-1", "withdraw1@tiggle.dev", "탈퇴예정회원");
        IssuedTokenPair deviceA = authTokenService.issueTokens(member.getId());
        IssuedTokenPair deviceB = authTokenService.issueTokens(member.getId());

        ResponseEntity<Void> withdrawResponse =
                deleteWithBearer(MEMBERS_ME_PATH, deviceA.accessToken().token());

        assertThat(withdrawResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String setCookie = withdrawResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .isNotNull()
                .contains(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=")
                .contains("Max-Age=0")
                .contains("Path=" + RefreshTokenCookieManager.REFRESH_TOKEN_COOKIE_PATH);

        Member reloaded = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(reloaded.getWithdrawnAt()).isNotNull();

        ResponseEntity<String> meAfterWithdraw =
                getWithBearer(MEMBERS_ME_PATH, deviceA.accessToken().token());
        assertThat(meAfterWithdraw.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(objectMapper.readTree(meAfterWithdraw.getBody()).path("code").asText())
                .isEqualTo("AUTH_INVALID_TOKEN");

        ResponseEntity<String> refreshDeviceA =
                postRefresh(deviceA.refreshToken().token());
        assertThat(refreshDeviceA.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(objectMapper.readTree(refreshDeviceA.getBody()).path("code").asText())
                .isEqualTo("AUTH_INVALID_TOKEN");

        ResponseEntity<String> refreshDeviceB =
                postRefresh(deviceB.refreshToken().token());
        assertThat(refreshDeviceB.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(objectMapper.readTree(refreshDeviceB.getBody()).path("code").asText())
                .isEqualTo("AUTH_INVALID_TOKEN");
    }

    @Test
    @DisplayName("동일 ACTIVE 회원을 동시에 읽은 상태에서 탈퇴가 먼저 커밋되면 뒤따른 권한 변경이 낙관적 락 충돌로 롤백되고 WITHDRAWN 상태가 보존된다")
    void concurrentWithdrawalBlocksStaleRoleUpdateWithOptimisticLock() {
        Member target = saveBuyer("concurrent-1", "concurrent1@tiggle.dev", "동시성회원");
        IssuedTokenPair tokens = authTokenService.issueTokens(target.getId());
        AuthenticatedMember authenticatedMember = new AuthenticatedMember(
                target.getId(),
                Role.BUYER,
                tokens.accessToken().jti(),
                tokens.accessToken().expiresAt());

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);
        TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
        requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> outerTx.executeWithoutResult(status -> {
                    Member staleMember =
                            memberRepository.findById(target.getId()).orElseThrow();
                    requiresNewTx.executeWithoutResult(innerStatus -> memberService.withdrawMe(authenticatedMember));
                    staleMember.grantOrganizer();
                }))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Member persisted = memberRepository.findById(target.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(persisted.getWithdrawnAt()).isNotNull();
        assertThat(persisted.getRole()).isEqualTo(Role.BUYER);
        assertThat(persisted.getVersion()).isEqualTo(1L);
    }

    @Test
    @DisplayName("ADMIN이 DELETE /api/v1/members/me를 호출하면 409 Conflict로 거절되고 기존 토큰이 유지된다")
    void rejectsAdminSelfWithdrawalWithConflictAndKeepsSessionActive() throws Exception {
        Member admin = saveAdmin("admin-withdraw", "admin-withdraw@tiggle.dev", "관리자");
        String adminAccessToken =
                authTokenService.issueTokens(admin.getId()).accessToken().token();

        ResponseEntity<String> response = deleteForStringWithBearer(MEMBERS_ME_PATH, adminAccessToken);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(objectMapper.readTree(response.getBody()).path("code").asText())
                .isEqualTo("AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED");

        ResponseEntity<String> meResponse = getWithBearer(MEMBERS_ME_PATH, adminAccessToken);
        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(meResponse.getBody()).path("role").asText())
                .isEqualTo(Role.ADMIN.name());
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

    private ResponseEntity<String> patchRole(Long memberId, String jsonBody, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(
                "/api/v1/admin/members/" + memberId + "/role",
                HttpMethod.PATCH,
                new HttpEntity<>(jsonBody, headers),
                String.class);
    }

    private ResponseEntity<String> getWithBearer(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<Void> deleteWithBearer(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), Void.class);
    }

    private ResponseEntity<String> deleteForStringWithBearer(String path, String bearerToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        return restTemplate.exchange(path, HttpMethod.DELETE, new HttpEntity<>(headers), String.class);
    }

    private ResponseEntity<String> postRefresh(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME + "=" + refreshToken);
        return restTemplate.exchange(REFRESH_PATH, HttpMethod.POST, new HttpEntity<>(headers), String.class);
    }

    @TestConfiguration
    static class OrganizerProbeConfig {

        @Bean
        OrganizerProbeController organizerProbeController() {
            return new OrganizerProbeController();
        }
    }

    @RestController
    static class OrganizerProbeController {

        @GetMapping(ORGANIZER_PROBE_PATH)
        String probe() {
            return "organizer-ok";
        }
    }
}
