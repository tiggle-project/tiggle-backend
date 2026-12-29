package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TokenService {

    private final TokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final AccessTokenBlacklist accessTokenBlacklist;
    private final SessionVersionStore sessionVersionStore;
    private final MemberRepository memberRepository;
    private final Clock clock;

    public TokenService(
            TokenProvider tokenProvider,
            RefreshTokenStore refreshTokenStore,
            AccessTokenBlacklist accessTokenBlacklist,
            SessionVersionStore sessionVersionStore,
            MemberRepository memberRepository,
            Clock clock) {
        this.tokenProvider = tokenProvider;
        this.refreshTokenStore = refreshTokenStore;
        this.accessTokenBlacklist = accessTokenBlacklist;
        this.sessionVersionStore = sessionVersionStore;
        this.memberRepository = memberRepository;
        this.clock = clock;
    }

    // 1. 로그인 성공·재발급 때 새 토큰 쌍을 만들고 Refresh Token을 저장
    public TokenPair issue(Long memberId) {
        long sessionVersion = sessionVersionStore.current(memberId);
        String accessToken = tokenProvider.createAccessToken(memberId, newJti(), sessionVersion);

        String refreshJti = newJti();
        String refreshToken = tokenProvider.createRefreshToken(memberId, refreshJti);
        refreshTokenStore.save(refreshJti, memberId, tokenProvider.refreshTokenLifetime());

        return new TokenPair(
                accessToken,
                tokenProvider.accessTokenLifetime().toSeconds(),
                refreshToken,
                tokenProvider.refreshTokenLifetime().toSeconds());
    }

    // 2. Refresh Token 회전: 쓴 토큰은 무효로 만들고, 이미 쓴 토큰이 다시 오면 탈취로 보고 모든 세션을 끊음
    public TokenPair refresh(String refreshToken) {
        TokenClaims claims = tokenProvider.parse(refreshToken, TokenType.REFRESH);

        RefreshTokenStore.ConsumeResult result = refreshTokenStore.consume(claims.jti(), claims.memberId());
        if (result == RefreshTokenStore.ConsumeResult.REUSED) {
            revokeAllSessions(claims.memberId());
            throw new AuthException(AuthErrorCode.REFRESH_TOKEN_REUSED);
        }
        if (result == RefreshTokenStore.ConsumeResult.NOT_FOUND) {
            throw new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }

        Member member = memberRepository
                .findById(claims.memberId())
                .orElseThrow(() -> new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN));
        if (!member.isActive()) {
            throw new AuthException(AuthErrorCode.WITHDRAWN_MEMBER);
        }
        return issue(member.getId());
    }

    // 3. 로그아웃: Refresh Token은 지우고, 남은 Access Token은 만료될 때까지 블랙리스트에 둠
    public void logout(LoginMember loginMember, String refreshToken) {
        TokenClaims refreshClaims = tokenProvider.parse(refreshToken, TokenType.REFRESH);
        if (refreshClaims.memberId().equals(loginMember.memberId())) {
            refreshTokenStore.delete(refreshClaims.jti(), loginMember.memberId());
        }
        blacklistAccessToken(loginMember);
    }

    // 4. 탈취 감지·탈퇴 때 회원의 모든 Refresh Token을 지우고 이미 발급한 Access Token도 거절되게 함
    public void revokeAllSessions(Long memberId) {
        refreshTokenStore.deleteAll(memberId);
        sessionVersionStore.increase(memberId, tokenProvider.accessTokenLifetime());
    }

    public void blacklistAccessToken(LoginMember loginMember) {
        Duration remaining = Duration.between(Instant.now(clock), loginMember.accessTokenExpiresAt());
        if (!remaining.isNegative() && !remaining.isZero()) {
            accessTokenBlacklist.add(loginMember.accessTokenJti(), remaining);
        }
    }

    private static String newJti() {
        return UUID.randomUUID().toString();
    }
}
