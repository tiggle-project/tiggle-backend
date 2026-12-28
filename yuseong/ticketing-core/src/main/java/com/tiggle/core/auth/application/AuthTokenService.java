package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.AccessTokenBlacklistStore;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenProvider;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Access Token과 Refresh Token 발급, 회전 재발급, 로그아웃 및 탈퇴 시 전체 세션 무효화를 조합하는 애플리케이션 서비스입니다.
 * Redis 세션 조작과 단건 회원 상태 조회가 섞여 있어 DB 커넥션을 불필요하게 점유하지 않도록 클래스 수준 트랜잭션을 두지 않습니다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthTokenService {

    private final TokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final AccessTokenBlacklistStore accessTokenBlacklistStore;
    private final MemberRepository memberRepository;
    private final Clock clock;

    public IssuedToken issueRefreshToken(Long memberId) {
        IssuedToken refreshToken = tokenProvider.issueRefreshToken(memberId);
        refreshTokenStore.save(memberId, refreshToken.jti(), refreshToken.ttl());
        return refreshToken;
    }

    public IssuedTokenPair issueTokens(Long memberId) {
        IssuedToken accessToken = tokenProvider.issueAccessToken(memberId);
        IssuedToken refreshToken = issueRefreshToken(memberId);
        return new IssuedTokenPair(accessToken, refreshToken);
    }

    public IssuedTokenPair refreshTokens(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BusinessException(AuthErrorCode.AUTHENTICATION_REQUIRED);
        }

        TokenClaims claims = tokenProvider.parse(refreshToken, TokenType.REFRESH);
        Long memberId = claims.memberId();

        Member member = memberRepository.findById(memberId).orElse(null);
        if (member == null || member.getStatus() != MemberStatus.ACTIVE) {
            log.warn(
                    "유효하지 않거나 탈퇴한 회원이 토큰 재발급을 시도했습니다. memberId={}, status={}",
                    memberId,
                    member == null ? "NOT_FOUND" : member.getStatus());
            refreshTokenStore.deleteAll(memberId);
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }

        IssuedToken newRefreshToken = tokenProvider.issueRefreshToken(memberId);
        // 회전 직후 동시 재사용 탐지 시 새 Access Token도 revoked-before 이하로 차단하기 위해 rotate 전에 발급 시각을 고정합니다.
        IssuedToken newAccessToken = tokenProvider.issueAccessToken(memberId);
        refreshTokenStore.rotate(memberId, claims.jti(), newRefreshToken.jti(), newRefreshToken.ttl());

        return new IssuedTokenPair(newAccessToken, newRefreshToken);
    }

    public void logout(AuthenticatedMember authenticatedMember, String refreshToken) {
        Objects.requireNonNull(authenticatedMember, "authenticatedMember must not be null");

        deleteRefreshSessionBestEffort(authenticatedMember.memberId(), refreshToken);
        blacklistAccessToken(authenticatedMember);
    }

    public void revokeAllTokens(AuthenticatedMember authenticatedMember) {
        Objects.requireNonNull(authenticatedMember, "authenticatedMember must not be null");

        refreshTokenStore.deleteAll(authenticatedMember.memberId());
        blacklistAccessToken(authenticatedMember);
    }

    private void blacklistAccessToken(AuthenticatedMember authenticatedMember) {
        Duration remainingTtl = Duration.between(clock.instant(), authenticatedMember.accessTokenExpiresAt());
        if (remainingTtl.isPositive()) {
            accessTokenBlacklistStore.blacklist(authenticatedMember.accessTokenJti(), remainingTtl);
        }
    }

    private void deleteRefreshSessionBestEffort(Long memberId, String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("로그아웃 요청에 리프레시 토큰 쿠키가 없어 세션 삭제를 생략합니다. memberId={}", memberId);
            return;
        }

        TokenClaims claims;
        try {
            claims = tokenProvider.parse(refreshToken, TokenType.REFRESH);
        } catch (BusinessException ex) {
            log.warn(
                    "로그아웃 요청의 리프레시 토큰이 유효하지 않아 세션 삭제를 생략합니다. memberId={}, code={}",
                    memberId,
                    ex.getErrorCode().getCode());
            return;
        }

        if (!memberId.equals(claims.memberId())) {
            log.warn(
                    "로그아웃 요청의 리프레시 토큰 소유자가 일치하지 않아 세션 삭제를 생략합니다. authenticatedMemberId={}, tokenMemberId={}",
                    memberId,
                    claims.memberId());
            return;
        }

        refreshTokenStore.delete(memberId, claims.jti());
    }
}
