package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.domain.RefreshTokenStore;
import com.tiggle.core.auth.infrastructure.JwtTokenProvider;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Access Token과 Refresh Token 발급 및 세션 저장을 조합하는 애플리케이션 서비스입니다. */
@Service
@RequiredArgsConstructor
public class AuthTokenService {

    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenStore refreshTokenStore;

    public IssuedTokenPair issueTokens(Long memberId) {
        IssuedToken accessToken = jwtTokenProvider.issueAccessToken(memberId);
        IssuedToken refreshToken = jwtTokenProvider.issueRefreshToken(memberId);
        Duration refreshTtl = Duration.between(refreshToken.issuedAt(), refreshToken.expiresAt());
        refreshTokenStore.save(memberId, refreshToken.jti(), refreshTtl);
        return new IssuedTokenPair(accessToken, refreshToken);
    }
}
