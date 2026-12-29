package com.tiggle.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.RefreshTokenStore;
import com.tiggle.core.auth.application.TokenClaims;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.application.TokenProvider;
import com.tiggle.core.auth.application.TokenType;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.infrastructure.oauth.OAuth2LoginSuccessHandler;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;

/**
 * M1-1 작업 2: 소셜 로그인과 토큰 발급.
 * 실제 Google에 접속하지 않도록, Google이 돌려준 것과 같은 모양의 인증 객체를 만들어 성공 핸들러를 부른다.
 */
@IntegrationTest
class SocialLoginIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OAuth2LoginSuccessHandler successHandler;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private TokenProvider tokenProvider;

    @Autowired
    private RefreshTokenStore refreshTokenStore;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthFixture authFixture;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("Google 로그인 시작 주소는 Google 인증 화면으로 보낸다")
    void authorizationRedirectsToGoogle() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(
                                "Location",
                                org.hamcrest.Matchers.startsWith("https://accounts.google.com/o/oauth2/v2/auth")));
    }

    @Test
    @DisplayName("처음 온 사용자는 BUYER로 가입되고 Access Token과 Refresh Token을 받는다")
    void newUserIsRegisteredAsBuyerAndReceivesTokens() throws Exception {
        MockHttpServletResponse response = loginWithGoogle("google-new-user", "new@example.com", "새회원");

        assertThat(response.getStatus()).isEqualTo(200);
        TokenPair tokenPair = objectMapper.readValue(response.getContentAsString(), TokenPair.class);

        Member member = memberRepository
                .findByProviderAndProviderId(SocialProvider.GOOGLE, "google-new-user")
                .orElseThrow();
        assertThat(memberRepository.count()).isEqualTo(1);
        assertThat(member.getRole()).isEqualTo(Role.BUYER);
        assertThat(member.getEmail()).isEqualTo("new@example.com");

        // Access Token: sub가 회원 ID이고 수명은 15분
        TokenClaims access = tokenProvider.parse(tokenPair.accessToken(), TokenType.ACCESS);
        assertThat(access.memberId()).isEqualTo(member.getId());
        assertThat(Duration.between(access.issuedAt(), access.expiresAt())).isEqualTo(Duration.ofMinutes(15));
        assertThat(tokenPair.accessTokenExpiresIn())
                .isEqualTo(Duration.ofMinutes(15).toSeconds());

        // Refresh Token: 수명 14일, 저장소에 들어 있음
        TokenClaims refresh = tokenProvider.parse(tokenPair.refreshToken(), TokenType.REFRESH);
        assertThat(Duration.between(refresh.issuedAt(), refresh.expiresAt())).isEqualTo(Duration.ofDays(14));
        assertThat(refreshTokenStore.exists(refresh.jti())).isTrue();
    }

    @Test
    @DisplayName("기존 회원이 다시 로그인하면 회원 수는 그대로이고 새 토큰을 받는다")
    void existingMemberLogsInWithoutNewRegistration() throws Exception {
        TokenPair first = objectMapper.readValue(
                loginWithGoogle("google-existing", "old@example.com", "기존회원").getContentAsString(), TokenPair.class);

        MockHttpServletResponse response = loginWithGoogle("google-existing", "old@example.com", "기존회원");
        TokenPair second = objectMapper.readValue(response.getContentAsString(), TokenPair.class);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(memberRepository.count()).isEqualTo(1);
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(tokenProvider.parse(second.accessToken(), TokenType.ACCESS).memberId())
                .isEqualTo(tokenProvider
                        .parse(first.accessToken(), TokenType.ACCESS)
                        .memberId());
    }

    private MockHttpServletResponse loginWithGoogle(String sub, String email, String name) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(
                new MockHttpServletRequest(), response, googleAuthentication(sub, email, name));
        return response;
    }

    static OAuth2AuthenticationToken googleAuthentication(String sub, String email, String name) {
        Instant now = Instant.now();
        OidcIdToken idToken = new OidcIdToken(
                "google-id-token",
                now,
                now.plusSeconds(3600),
                Map.of("sub", sub, "email", email, "name", name, "iss", "https://accounts.google.com"));
        DefaultOidcUser oidcUser = new DefaultOidcUser(List.of(new SimpleGrantedAuthority("OIDC_USER")), idToken);
        return new OAuth2AuthenticationToken(oidcUser, oidcUser.getAuthorities(), "google");
    }
}
