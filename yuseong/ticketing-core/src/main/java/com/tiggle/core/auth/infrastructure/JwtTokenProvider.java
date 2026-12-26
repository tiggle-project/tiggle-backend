package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenProvider;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(JwtProperties.class)
public class JwtTokenProvider implements TokenProvider {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String CLAIM_TOKEN_TYPE = "typ";
    private static final String CLAIM_ISSUED_AT_MILLIS = "iat_ms";

    private final SecretKey signingKey;
    private final JwtParser jwtParser;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtTokenProvider(JwtProperties properties, Clock clock) {
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        byte[] secretBytes =
                properties.secret() == null ? new byte[0] : properties.secret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT 시크릿 키는 HS256 기준 최소 32바이트(256비트) 이상이어야 합니다.");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        this.jwtParser = Jwts.parser()
                .verifyWith(signingKey)
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    @Override
    public IssuedToken issueAccessToken(Long memberId) {
        return issueToken(memberId, TokenType.ACCESS, properties.accessTokenTtl());
    }

    @Override
    public IssuedToken issueRefreshToken(Long memberId) {
        return issueToken(memberId, TokenType.REFRESH, properties.refreshTokenTtl());
    }

    @Override
    public TokenClaims parse(String token, TokenType expectedType) {
        if (token == null || token.isBlank() || expectedType == null) {
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }
        try {
            Claims claims = jwtParser.parseSignedClaims(token).getPayload();
            return toTokenClaims(claims, expectedType);
        } catch (ExpiredJwtException e) {
            throw new BusinessException(AuthErrorCode.EXPIRED_TOKEN);
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }
    }

    private IssuedToken issueToken(Long memberId, TokenType tokenType, Duration ttl) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        // 표준 iat(초 단위) 호환성을 유지하면서 같은 초 내 재발급과 무효화를 구분하기 위해 밀리초 정밀도 iat_ms를 함께 기록합니다.
        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant expiresAt = issuedAt.plus(ttl);
        String jti = UUID.randomUUID().toString();

        String token = Jwts.builder()
                .subject(String.valueOf(memberId))
                .id(jti)
                .claim(CLAIM_TOKEN_TYPE, tokenType.name())
                .claim(CLAIM_ISSUED_AT_MILLIS, issuedAt.toEpochMilli())
                .issuedAt(Date.from(issuedAt.truncatedTo(ChronoUnit.SECONDS)))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();

        return IssuedToken.builder()
                .token(token)
                .tokenType(tokenType)
                .jti(jti)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
    }

    private TokenClaims toTokenClaims(Claims claims, TokenType expectedType) {
        String subject = claims.getSubject();
        String jti = claims.getId();
        String rawType = claims.get(CLAIM_TOKEN_TYPE, String.class);
        Date issuedAt = claims.getIssuedAt();
        Date expiresAt = claims.getExpiration();

        if (subject == null
                || jti == null
                || jti.isBlank()
                || rawType == null
                || issuedAt == null
                || expiresAt == null) {
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }

        TokenType actualType = TokenType.valueOf(rawType);
        if (actualType != expectedType) {
            throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
        }

        Instant preciseIssuedAt = resolveIssuedAt(claims, issuedAt);
        return TokenClaims.builder()
                .memberId(Long.valueOf(subject))
                .tokenType(actualType)
                .jti(jti)
                .issuedAt(preciseIssuedAt)
                .expiresAt(expiresAt.toInstant())
                .build();
    }

    private Instant resolveIssuedAt(Claims claims, Date standardIssuedAt) {
        Object rawIssuedAtMillis = claims.get(CLAIM_ISSUED_AT_MILLIS);
        if (rawIssuedAtMillis == null) {
            return standardIssuedAt.toInstant();
        }
        if (rawIssuedAtMillis instanceof Number number) {
            return Instant.ofEpochMilli(number.longValue());
        }
        throw new BusinessException(AuthErrorCode.INVALID_TOKEN);
    }
}
