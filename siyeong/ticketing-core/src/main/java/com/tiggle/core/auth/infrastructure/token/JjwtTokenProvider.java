package com.tiggle.core.auth.infrastructure.token;

import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.auth.application.AuthException;
import com.tiggle.core.auth.application.TokenClaims;
import com.tiggle.core.auth.application.TokenProvider;
import com.tiggle.core.auth.application.TokenType;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

@Component
public class JjwtTokenProvider implements TokenProvider {

    private static final String TYPE_CLAIM = "typ";
    private static final String SESSION_VERSION_CLAIM = "sv";

    private final JwtProperties properties;
    private final SecretKey key;
    private final Clock clock;

    public JjwtTokenProvider(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.clock = clock;
    }

    @Override
    public String createAccessToken(Long memberId, String jti, long sessionVersion) {
        // 1. 클레임은 회원 ID(sub), 토큰 ID(jti), 종류, 세션 버전만 넣고 권한은 매 요청 DB에서 읽음
        Instant now = Instant.now(clock);
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(memberId))
                .id(jti)
                .claim(TYPE_CLAIM, TokenType.ACCESS.name())
                .claim(SESSION_VERSION_CLAIM, sessionVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.accessTokenTtl())))
                .signWith(key)
                .compact();
    }

    @Override
    public String createRefreshToken(Long memberId, String jti) {
        // 1. Refresh Token도 서명한 JWT로 만들어 저장소 조회 전에 위조·만료를 먼저 거름
        Instant now = Instant.now(clock);
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(memberId))
                .id(jti)
                .claim(TYPE_CLAIM, TokenType.REFRESH.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.refreshTokenTtl())))
                .signWith(key)
                .compact();
    }

    @Override
    public TokenClaims parse(String token, TokenType expectedType) {
        try {
            // 1. 서명·만료·발급자 확인
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(properties.issuer())
                    .clock(() -> Date.from(Instant.now(clock)))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            // 2. Access Token 자리에 Refresh Token을 넣는 식의 혼용 차단
            if (!expectedType.name().equals(claims.get(TYPE_CLAIM, String.class))) {
                throw invalid(expectedType);
            }
            Number sessionVersion = claims.get(SESSION_VERSION_CLAIM, Number.class);
            return new TokenClaims(
                    Long.valueOf(claims.getSubject()),
                    claims.getId(),
                    expectedType,
                    sessionVersion == null ? 0L : sessionVersion.longValue(),
                    claims.getIssuedAt().toInstant(),
                    claims.getExpiration().toInstant());
        } catch (ExpiredJwtException e) {
            throw expectedType == TokenType.ACCESS
                    ? new AuthException(AuthErrorCode.EXPIRED_ACCESS_TOKEN)
                    : new AuthException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        } catch (JwtException | IllegalArgumentException e) {
            throw invalid(expectedType);
        }
    }

    @Override
    public Duration accessTokenLifetime() {
        return properties.accessTokenTtl();
    }

    @Override
    public Duration refreshTokenLifetime() {
        return properties.refreshTokenTtl();
    }

    private static AuthException invalid(TokenType type) {
        return new AuthException(
                type == TokenType.ACCESS ? AuthErrorCode.INVALID_ACCESS_TOKEN : AuthErrorCode.INVALID_REFRESH_TOKEN);
    }
}
