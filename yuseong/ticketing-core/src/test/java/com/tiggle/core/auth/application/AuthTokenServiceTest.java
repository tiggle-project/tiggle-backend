package com.tiggle.core.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenProvider;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private static final Duration ACCESS_TTL = Duration.ofMinutes(10);
    private static final Duration REFRESH_TTL = Duration.ofDays(14);

    @Mock
    private TokenProvider jwtTokenProvider;

    @Mock
    private RefreshTokenStore refreshTokenStore;

    @Mock
    private AccessTokenBlacklistStore accessTokenBlacklistStore;

    @Mock
    private MemberRepository memberRepository;

    private AuthTokenService authTokenService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        authTokenService = new AuthTokenService(
                jwtTokenProvider, refreshTokenStore, accessTokenBlacklistStore, memberRepository, fixedClock);
    }

    @Test
    @DisplayName("Refresh Token 단독 발급 시 Refresh Token만 생성해 Redis 세션을 저장한다")
    void issuesRefreshTokenOnlyAndSavesRefreshSession() {
        IssuedToken refreshToken =
                new IssuedToken("refresh-only", TokenType.REFRESH, "rt-jti-only", NOW, NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.issueRefreshToken(42L)).willReturn(refreshToken);

        IssuedToken issued = authTokenService.issueRefreshToken(42L);

        assertThat(issued).isEqualTo(refreshToken);
        verify(refreshTokenStore).save(42L, "rt-jti-only", REFRESH_TTL);
        verify(jwtTokenProvider, never()).issueAccessToken(any());
    }

    @Test
    @DisplayName("토큰 발급 시 Access Token과 Refresh Token을 생성하고 Refresh 세션을 저장한다")
    void issuesTokenPairAndSavesRefreshSession() {
        IssuedToken accessToken = new IssuedToken("access-1", TokenType.ACCESS, "at-jti-1", NOW, NOW.plus(ACCESS_TTL));
        IssuedToken refreshToken =
                new IssuedToken("refresh-1", TokenType.REFRESH, "rt-jti-1", NOW, NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.issueAccessToken(42L)).willReturn(accessToken);
        given(jwtTokenProvider.issueRefreshToken(42L)).willReturn(refreshToken);

        IssuedTokenPair pair = authTokenService.issueTokens(42L);

        assertThat(pair.accessToken()).isEqualTo(accessToken);
        assertThat(pair.refreshToken()).isEqualTo(refreshToken);
        verify(refreshTokenStore).save(42L, "rt-jti-1", REFRESH_TTL);
    }

    @Test
    @DisplayName("유효한 Refresh Token과 활성 회원이면 Access Token 발급 시각을 회전 전에 고정한 뒤 세션을 회전한다")
    void refreshesTokensAndRotatesSessionForActiveMember() {
        TokenClaims oldClaims =
                new TokenClaims(42L, TokenType.REFRESH, "old-rt-jti", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));
        Member activeMember = createActiveMember(42L);
        IssuedToken newRefreshToken =
                new IssuedToken("new-refresh", TokenType.REFRESH, "new-rt-jti", NOW, NOW.plus(REFRESH_TTL));
        IssuedToken newAccessToken =
                new IssuedToken("new-access", TokenType.ACCESS, "new-at-jti", NOW, NOW.plus(ACCESS_TTL));

        given(jwtTokenProvider.parse("old-refresh", TokenType.REFRESH)).willReturn(oldClaims);
        given(memberRepository.findById(42L)).willReturn(Optional.of(activeMember));
        given(jwtTokenProvider.issueRefreshToken(42L)).willReturn(newRefreshToken);
        given(jwtTokenProvider.issueAccessToken(42L)).willReturn(newAccessToken);

        IssuedTokenPair pair = authTokenService.refreshTokens("old-refresh");

        assertThat(pair.accessToken()).isEqualTo(newAccessToken);
        assertThat(pair.refreshToken()).isEqualTo(newRefreshToken);
        InOrder inOrder = inOrder(jwtTokenProvider, refreshTokenStore);
        inOrder.verify(jwtTokenProvider).issueAccessToken(42L);
        inOrder.verify(refreshTokenStore).rotate(42L, "old-rt-jti", "new-rt-jti", REFRESH_TTL);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Refresh Token 쿠키가 누락되거나 비어 있으면 AUTHENTICATION_REQUIRED 예외를 던진다")
    void throwsAuthenticationRequiredWhenRefreshTokenIsBlank(String blankToken) {
        assertThatThrownBy(() -> authTokenService.refreshTokens(blankToken))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTHENTICATION_REQUIRED);

        verify(jwtTokenProvider, never()).parse(any(), any());
        verify(memberRepository, never()).findById(any());
        verify(refreshTokenStore, never()).rotate(any(), any(), any(), any());
    }

    @Test
    @DisplayName("만료되거나 변조된 Refresh Token이면 파싱 예외를 그대로 전파하고 DB와 Redis를 호출하지 않는다")
    void propagatesParseExceptionWhenRefreshTokenIsExpiredOrInvalid() {
        given(jwtTokenProvider.parse("expired-refresh", TokenType.REFRESH))
                .willThrow(new BusinessException(AuthErrorCode.EXPIRED_TOKEN));

        assertThatThrownBy(() -> authTokenService.refreshTokens("expired-refresh"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.EXPIRED_TOKEN);

        verify(memberRepository, never()).findById(any());
        verify(refreshTokenStore, never()).rotate(any(), any(), any(), any());
    }

    @Test
    @DisplayName("탈퇴한 회원이 토큰 재발급을 시도하면 전체 세션을 삭제하고 INVALID_TOKEN 예외를 던진다")
    void deletesAllSessionsAndThrowsInvalidTokenWhenMemberIsWithdrawn() {
        TokenClaims claims =
                new TokenClaims(42L, TokenType.REFRESH, "rt-jti", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));
        Member withdrawnMember = createActiveMember(42L);
        withdrawnMember.withdraw(NOW.minusSeconds(10));

        given(jwtTokenProvider.parse("withdrawn-refresh", TokenType.REFRESH)).willReturn(claims);
        given(memberRepository.findById(42L)).willReturn(Optional.of(withdrawnMember));

        assertThatThrownBy(() -> authTokenService.refreshTokens("withdrawn-refresh"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(refreshTokenStore).deleteAll(42L);
        verify(refreshTokenStore, never()).rotate(any(), any(), any(), any());
        verify(jwtTokenProvider, never()).issueAccessToken(any());
    }

    @Test
    @DisplayName("존재하지 않는 회원이 토큰 재발급을 시도하면 전체 세션을 삭제하고 INVALID_TOKEN 예외를 던진다")
    void deletesAllSessionsAndThrowsInvalidTokenWhenMemberNotFound() {
        TokenClaims claims =
                new TokenClaims(999L, TokenType.REFRESH, "rt-jti", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("unknown-refresh", TokenType.REFRESH)).willReturn(claims);
        given(memberRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> authTokenService.refreshTokens("unknown-refresh"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        verify(refreshTokenStore).deleteAll(999L);
        verify(refreshTokenStore, never()).rotate(any(), any(), any(), any());
    }

    @Test
    @DisplayName("이미 사용된 Refresh Token 재사용이 탐지되면 REFRESH_TOKEN_REUSED 예외를 전파한다")
    void propagatesReusedExceptionWhenRotateFails() {
        TokenClaims oldClaims =
                new TokenClaims(42L, TokenType.REFRESH, "used-rt-jti", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));
        Member activeMember = createActiveMember(42L);
        IssuedToken newRefreshToken =
                new IssuedToken("new-refresh", TokenType.REFRESH, "new-rt-jti", NOW, NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("used-refresh", TokenType.REFRESH)).willReturn(oldClaims);
        given(memberRepository.findById(42L)).willReturn(Optional.of(activeMember));
        given(jwtTokenProvider.issueRefreshToken(42L)).willReturn(newRefreshToken);
        doThrow(new BusinessException(AuthErrorCode.REFRESH_TOKEN_REUSED))
                .when(refreshTokenStore)
                .rotate(42L, "used-rt-jti", "new-rt-jti", REFRESH_TTL);

        assertThatThrownBy(() -> authTokenService.refreshTokens("used-refresh"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.REFRESH_TOKEN_REUSED);
    }

    @Test
    @DisplayName("정상 로그아웃 시 본인 Refresh 세션을 먼저 삭제한 뒤 Access Token을 남은 TTL만큼 블랙리스트에 등록한다")
    void deletesOwnedRefreshSessionBeforeBlacklistingAccessTokenOnLogout() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-1", NOW.plusSeconds(420));
        TokenClaims refreshClaims =
                new TokenClaims(42L, TokenType.REFRESH, "rt-jti-1", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("valid-refresh", TokenType.REFRESH)).willReturn(refreshClaims);

        authTokenService.logout(member, "valid-refresh");

        InOrder inOrder = inOrder(refreshTokenStore, accessTokenBlacklistStore);
        inOrder.verify(refreshTokenStore).delete(42L, "rt-jti-1");
        inOrder.verify(accessTokenBlacklistStore).blacklist("at-jti-1", Duration.ofSeconds(420));
    }

    @Test
    @DisplayName("로그아웃 중 Refresh 세션 삭제에서 예외가 발생하면 Access Token을 블랙리스트에 등록하지 않는다")
    void skipsBlacklistWhenRefreshSessionDeletionThrowsOnLogout() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-fail", NOW.plusSeconds(420));
        TokenClaims refreshClaims =
                new TokenClaims(42L, TokenType.REFRESH, "rt-jti-fail", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("valid-refresh", TokenType.REFRESH)).willReturn(refreshClaims);
        doThrow(new RuntimeException("redis timeout")).when(refreshTokenStore).delete(42L, "rt-jti-fail");

        assertThatThrownBy(() -> authTokenService.logout(member, "valid-refresh"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("redis timeout");

        verify(accessTokenBlacklistStore, never()).blacklist(any(), any());
    }

    @Test
    @DisplayName("로그아웃 시 Access Token의 남은 만료 시간이 0 이하이면 블랙리스트 등록을 생략한다")
    void skipsBlacklistWhenAccessTokenHasNoRemainingTtl() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-expired", NOW);
        TokenClaims refreshClaims =
                new TokenClaims(42L, TokenType.REFRESH, "rt-jti-1", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("valid-refresh", TokenType.REFRESH)).willReturn(refreshClaims);

        authTokenService.logout(member, "valid-refresh");

        verify(accessTokenBlacklistStore, never()).blacklist(any(), any());
        verify(refreshTokenStore).delete(42L, "rt-jti-1");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("로그아웃 시 Refresh 쿠키가 없거나 비어 있어도 Access Token을 블랙리스트에 등록하고 정상 완료한다")
    void completesLogoutIdempotentlyWhenRefreshCookieIsBlank(String blankRefreshToken) {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-2", NOW.plusSeconds(300));

        authTokenService.logout(member, blankRefreshToken);

        verify(accessTokenBlacklistStore).blacklist("at-jti-2", Duration.ofSeconds(300));
        verify(jwtTokenProvider, never()).parse(any(), any());
        verify(refreshTokenStore, never()).delete(any(), any());
    }

    @Test
    @DisplayName("로그아웃 시 Refresh 쿠키가 만료되었거나 변조되어도 Access Token을 블랙리스트에 등록하고 정상 완료한다")
    void completesLogoutIdempotentlyWhenRefreshCookieIsInvalid() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-3", NOW.plusSeconds(300));
        given(jwtTokenProvider.parse("tampered-refresh", TokenType.REFRESH))
                .willThrow(new BusinessException(AuthErrorCode.INVALID_TOKEN));

        authTokenService.logout(member, "tampered-refresh");

        verify(accessTokenBlacklistStore).blacklist("at-jti-3", Duration.ofSeconds(300));
        verify(refreshTokenStore, never()).delete(any(), any());
    }

    @Test
    @DisplayName("로그아웃 시 타인 소유의 Refresh 쿠키가 전달되면 타인 세션을 삭제하지 않고 정상 완료한다")
    void doesNotDeleteOtherMembersRefreshSessionOnLogout() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-4", NOW.plusSeconds(300));
        TokenClaims otherMembersClaims =
                new TokenClaims(99L, TokenType.REFRESH, "other-rt-jti", NOW.minusSeconds(60), NOW.plus(REFRESH_TTL));

        given(jwtTokenProvider.parse("other-refresh", TokenType.REFRESH)).willReturn(otherMembersClaims);

        authTokenService.logout(member, "other-refresh");

        verify(accessTokenBlacklistStore).blacklist("at-jti-4", Duration.ofSeconds(300));
        verify(refreshTokenStore, never()).delete(any(), any());
    }

    @Test
    @DisplayName("전체 토큰 무효화 시 해당 회원의 모든 Refresh 세션을 삭제하고 현재 Access Token을 블랙리스트에 등록한다")
    void deletesAllRefreshSessionsAndBlacklistsCurrentAccessTokenOnRevokeAll() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-withdraw", NOW.plusSeconds(480));

        authTokenService.revokeAllTokens(member);

        verify(refreshTokenStore).deleteAll(42L);
        verify(accessTokenBlacklistStore).blacklist("at-jti-withdraw", Duration.ofSeconds(480));
    }

    @Test
    @DisplayName("전체 토큰 무효화 시 Access Token의 남은 만료 시간이 0 이하이면 전체 Refresh 세션만 삭제한다")
    void deletesAllRefreshSessionsAndSkipsBlacklistWhenAccessTokenExpiredOnRevokeAll() {
        AuthenticatedMember member = new AuthenticatedMember(42L, Role.BUYER, "at-jti-expired", NOW.minusSeconds(1));

        authTokenService.revokeAllTokens(member);

        verify(refreshTokenStore).deleteAll(42L);
        verify(accessTokenBlacklistStore, never()).blacklist(any(), any());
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
}
