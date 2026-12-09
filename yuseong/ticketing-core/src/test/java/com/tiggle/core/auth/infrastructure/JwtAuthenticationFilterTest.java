package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private AccessTokenBlacklistStore blacklistStore;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private AuthenticationEntryPoint authenticationEntryPoint;

    @Mock
    private FilterChain filterChain;

    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthenticationFilter(
                jwtTokenProvider, blacklistStore, memberRepository, authenticationEntryPoint);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Authorization 헤더가 없으면 인증을 설정하지 않고 다음 필터로 통과시킨다")
    void passesThroughWithoutAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
        verify(authenticationEntryPoint, never()).commence(any(), any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/auth/token/refresh와 공개 경로는 만료된 Bearer 헤더가 있어도 필터를 건너뛴다")
    void skipsFilterForTokenRefreshAndPublicEndpointsEvenWithInvalidBearerHeader() throws Exception {
        MockHttpServletRequest refreshRequest = new MockHttpServletRequest("POST", "/api/v1/auth/token/refresh");
        refreshRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer expired-access-token");
        MockHttpServletResponse refreshResponse = new MockHttpServletResponse();

        filter.doFilter(refreshRequest, refreshResponse, filterChain);

        MockHttpServletRequest healthRequest = new MockHttpServletRequest("GET", "/actuator/health");
        healthRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token");
        MockHttpServletResponse healthResponse = new MockHttpServletResponse();

        filter.doFilter(healthRequest, healthResponse, filterChain);

        MockHttpServletRequest oauthRequest = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        oauthRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid-access-token");
        MockHttpServletResponse oauthResponse = new MockHttpServletResponse();

        filter.doFilter(oauthRequest, oauthResponse, filterChain);

        verify(jwtTokenProvider, never()).parse(any(), any());
        verify(authenticationEntryPoint, never()).commence(any(), any(), any());
        verify(filterChain).doFilter(refreshRequest, refreshResponse);
        verify(filterChain).doFilter(healthRequest, healthResponse);
        verify(filterChain).doFilter(oauthRequest, oauthResponse);
    }

    @Test
    @DisplayName("GET /api/v1/auth/token/refresh처럼 메서드가 다르면 필터 제외 대상이 아니다")
    void doesNotSkipFilterWhenHttpMethodDoesNotMatchRefreshEndpoint() {
        MockHttpServletRequest getRefreshRequest = new MockHttpServletRequest("GET", "/api/v1/auth/token/refresh");

        assertThat(filter.shouldNotFilter(getRefreshRequest)).isFalse();
    }

    @Test
    @DisplayName("Authorization 헤더가 Bearer 형식이 아니면 인증을 설정하지 않고 다음 필터로 통과시킨다")
    void passesThroughWithNonBearerHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(request, response);
        verify(authenticationEntryPoint, never()).commence(any(), any(), any());
    }

    @Test
    @DisplayName("Bearer 접두사 뒤에 토큰이 비어 있으면 INVALID_TOKEN으로 EntryPoint를 호출하고 체인을 중단한다")
    void failsWithInvalidTokenWhenBearerTokenIsBlank() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.INVALID_TOKEN);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("유효한 Access Token과 활성 회원이면 최신 권한을 SecurityContext에 등록하고 다음 필터로 통과시킨다")
    void authenticatesActiveMemberWithLatestRole() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer valid-access-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        TokenClaims claims = new TokenClaims(42L, TokenType.ACCESS, "jti-1", NOW, NOW.plusSeconds(600));
        Member member = createActiveMember(42L);
        member.grantOrganizer();

        given(jwtTokenProvider.parse("valid-access-token", TokenType.ACCESS)).willReturn(claims);
        given(blacklistStore.isBlacklisted("jti-1")).willReturn(false);
        given(memberRepository.findById(42L)).willReturn(Optional.of(member));

        filter.doFilter(request, response, filterChain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal())
                .isEqualTo(new AuthenticatedMember(42L, Role.ORGANIZER, "jti-1", NOW.plusSeconds(600)));
        assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("ROLE_ORGANIZER");
        verify(filterChain).doFilter(request, response);
        verify(authenticationEntryPoint, never()).commence(any(), any(), any());
    }

    @Test
    @DisplayName("소문자 bearer 접두사로 전달된 유효한 Access Token도 대소문자 무관하게 인증한다")
    void authenticatesWithLowercaseBearerPrefix() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "bearer valid-access-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        TokenClaims claims = new TokenClaims(42L, TokenType.ACCESS, "jti-lower", NOW, NOW.plusSeconds(600));
        Member member = createActiveMember(42L);

        given(jwtTokenProvider.parse("valid-access-token", TokenType.ACCESS)).willReturn(claims);
        given(blacklistStore.isBlacklisted("jti-lower")).willReturn(false);
        given(memberRepository.findById(42L)).willReturn(Optional.of(member));

        filter.doFilter(request, response, filterChain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal())
                .isEqualTo(new AuthenticatedMember(42L, Role.BUYER, "jti-lower", NOW.plusSeconds(600)));
        verify(filterChain).doFilter(request, response);
        verify(authenticationEntryPoint, never()).commence(any(), any(), any());
    }

    @Test
    @DisplayName("서명 변조 등 유효하지 않은 토큰이면 기존 SecurityContext를 비우고 INVALID_TOKEN으로 EntryPoint를 호출한다")
    void failsWithInvalidTokenAndClearsExistingSecurityContext() throws Exception {
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        new AuthenticatedMember(1L, Role.BUYER, "jti-existing", NOW.plusSeconds(600)),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_BUYER"))));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer tampered-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        given(jwtTokenProvider.parse("tampered-token", TokenType.ACCESS))
                .willThrow(new BusinessException(AuthErrorCode.INVALID_TOKEN));

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.INVALID_TOKEN);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("만료된 토큰이면 EXPIRED_TOKEN으로 EntryPoint를 호출하고 필터 체인을 중단한다")
    void failsWithExpiredTokenError() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer expired-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        given(jwtTokenProvider.parse("expired-token", TokenType.ACCESS))
                .willThrow(new BusinessException(AuthErrorCode.EXPIRED_TOKEN));

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.EXPIRED_TOKEN);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("블랙리스트에 등록된 Access Token이면 INVALID_TOKEN으로 EntryPoint를 호출하고 DB 조회를 생략한다")
    void failsWithInvalidTokenWhenBlacklisted() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer blacklisted-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        TokenClaims claims = new TokenClaims(42L, TokenType.ACCESS, "jti-blacklisted", NOW, NOW.plusSeconds(600));
        given(jwtTokenProvider.parse("blacklisted-token", TokenType.ACCESS)).willReturn(claims);
        given(blacklistStore.isBlacklisted("jti-blacklisted")).willReturn(true);

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.INVALID_TOKEN);
        verify(memberRepository, never()).findById(any());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("탈퇴한 회원의 토큰이면 INVALID_TOKEN으로 EntryPoint를 호출하고 필터 체인을 중단한다")
    void failsWithInvalidTokenWhenMemberIsWithdrawn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer withdrawn-member-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        TokenClaims claims = new TokenClaims(42L, TokenType.ACCESS, "jti-2", NOW, NOW.plusSeconds(600));
        Member withdrawnMember = createActiveMember(42L);
        withdrawnMember.withdraw(NOW);

        given(jwtTokenProvider.parse("withdrawn-member-token", TokenType.ACCESS))
                .willReturn(claims);
        given(blacklistStore.isBlacklisted("jti-2")).willReturn(false);
        given(memberRepository.findById(42L)).willReturn(Optional.of(withdrawnMember));

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.INVALID_TOKEN);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    @DisplayName("존재하지 않는 회원의 토큰이면 INVALID_TOKEN으로 EntryPoint를 호출하고 필터 체인을 중단한다")
    void failsWithInvalidTokenWhenMemberNotFound() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/members/me");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer unknown-member-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        TokenClaims claims = new TokenClaims(999L, TokenType.ACCESS, "jti-3", NOW, NOW.plusSeconds(600));
        given(jwtTokenProvider.parse("unknown-member-token", TokenType.ACCESS)).willReturn(claims);
        given(blacklistStore.isBlacklisted("jti-3")).willReturn(false);
        given(memberRepository.findById(999L)).willReturn(Optional.empty());

        filter.doFilter(request, response, filterChain);

        verifyAuthenticationFailed(request, response, AuthErrorCode.INVALID_TOKEN);
        verify(filterChain, never()).doFilter(any(), any());
    }

    private Member createActiveMember(Long id) {
        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-" + id)
                .email("user" + id + "@tiggle.dev")
                .name("테스터")
                .build();
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    private void verifyAuthenticationFailed(
            MockHttpServletRequest request, MockHttpServletResponse response, AuthErrorCode expectedErrorCode)
            throws Exception {
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        ArgumentCaptor<AuthenticationException> captor = ArgumentCaptor.forClass(AuthenticationException.class);
        verify(authenticationEntryPoint).commence(eq(request), eq(response), captor.capture());
        assertThat(captor.getValue())
                .isInstanceOf(JwtAuthenticationException.class)
                .extracting("errorCode")
                .isEqualTo(expectedErrorCode);
    }
}
