package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.TokenClaims;
import com.tiggle.core.auth.domain.TokenType;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtTokenProviderTest {

    private static final String TEST_SECRET = "test-only-tiggle-jwt-secret-key-with-at-least-32-bytes-length";
    private static final String OTHER_SECRET = "another-secret-key-with-at-least-32-bytes-length-for-tamper-test";
    private static final Duration ACCESS_TTL = Duration.ofMinutes(10);
    private static final Duration REFRESH_TTL = Duration.ofDays(14);
    private static final Instant BASE_TIME = Instant.parse("2026-12-04T09:00:00Z");

    @Test
    @DisplayName("Access Token을 발급하고 파싱하면 회원 ID, ACCESS 타입, jti, 10분 만료 시각을 복원한다")
    void issueAndParseAccessToken() {
        JwtTokenProvider provider = createProvider(TEST_SECRET, BASE_TIME);

        IssuedToken issued = provider.issueAccessToken(42L);
        TokenClaims claims = provider.parse(issued.token(), TokenType.ACCESS);

        assertThat(issued.jti()).isNotBlank();
        assertThat(issued.issuedAt()).isEqualTo(BASE_TIME);
        assertThat(issued.expiresAt()).isEqualTo(BASE_TIME.plus(ACCESS_TTL));
        assertThat(claims.memberId()).isEqualTo(42L);
        assertThat(claims.tokenType()).isEqualTo(TokenType.ACCESS);
        assertThat(claims.jti()).isEqualTo(issued.jti());
        assertThat(claims.issuedAt()).isEqualTo(BASE_TIME);
        assertThat(claims.expiresAt()).isEqualTo(BASE_TIME.plus(ACCESS_TTL));
    }

    @Test
    @DisplayName("Refresh Token을 발급하고 파싱하면 회원 ID, REFRESH 타입, jti, 14일 만료 시각을 복원한다")
    void issueAndParseRefreshToken() {
        JwtTokenProvider provider = createProvider(TEST_SECRET, BASE_TIME);

        IssuedToken issued = provider.issueRefreshToken(99L);
        TokenClaims claims = provider.parse(issued.token(), TokenType.REFRESH);

        assertThat(issued.jti()).isNotBlank();
        assertThat(issued.issuedAt()).isEqualTo(BASE_TIME);
        assertThat(issued.expiresAt()).isEqualTo(BASE_TIME.plus(REFRESH_TTL));
        assertThat(claims.memberId()).isEqualTo(99L);
        assertThat(claims.tokenType()).isEqualTo(TokenType.REFRESH);
        assertThat(claims.jti()).isEqualTo(issued.jti());
        assertThat(claims.issuedAt()).isEqualTo(BASE_TIME);
        assertThat(claims.expiresAt()).isEqualTo(BASE_TIME.plus(REFRESH_TTL));
    }

    @Test
    @DisplayName("만료 시각이 지난 토큰을 파싱하면 EXPIRED_TOKEN 예외가 발생한다")
    void parseExpiredTokenThrowsExpiredTokenError() {
        JwtTokenProvider issuer = createProvider(TEST_SECRET, BASE_TIME);
        IssuedToken issued = issuer.issueAccessToken(42L);

        JwtTokenProvider expiredVerifier =
                createProvider(TEST_SECRET, BASE_TIME.plus(ACCESS_TTL).plusSeconds(1));

        assertThatThrownBy(() -> expiredVerifier.parse(issued.token(), TokenType.ACCESS))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.EXPIRED_TOKEN);
    }

    @Test
    @DisplayName("다른 시크릿으로 서명되었거나 변조된 토큰을 파싱하면 INVALID_TOKEN 예외가 발생한다")
    void parseTamperedOrWrongSignatureTokenThrowsInvalidTokenError() {
        JwtTokenProvider otherProvider = createProvider(OTHER_SECRET, BASE_TIME);
        IssuedToken foreignToken = otherProvider.issueAccessToken(42L);

        JwtTokenProvider provider = createProvider(TEST_SECRET, BASE_TIME);

        assertThatThrownBy(() -> provider.parse(foreignToken.token(), TokenType.ACCESS))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);
    }

    @Test
    @DisplayName("기대한 토큰 타입과 다른 토큰을 파싱하면 INVALID_TOKEN 예외가 발생한다")
    void parseTokenWithMismatchedTypeThrowsInvalidTokenError() {
        JwtTokenProvider provider = createProvider(TEST_SECRET, BASE_TIME);
        IssuedToken accessToken = provider.issueAccessToken(42L);
        IssuedToken refreshToken = provider.issueRefreshToken(42L);

        assertThatThrownBy(() -> provider.parse(accessToken.token(), TokenType.REFRESH))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        assertThatThrownBy(() -> provider.parse(refreshToken.token(), TokenType.ACCESS))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);
    }

    @Test
    @DisplayName("비어 있거나 형식이 잘못된 토큰을 파싱하면 INVALID_TOKEN 예외가 발생한다")
    void parseBlankOrMalformedTokenThrowsInvalidTokenError() {
        JwtTokenProvider provider = createProvider(TEST_SECRET, BASE_TIME);

        assertThatThrownBy(() -> provider.parse("   ", TokenType.ACCESS))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);

        assertThatThrownBy(() -> provider.parse("not-a-jwt-token", TokenType.ACCESS))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.INVALID_TOKEN);
    }

    @Test
    @DisplayName("시크릿 키가 32바이트 미만이면 JwtTokenProvider 생성 시 예외가 발생한다")
    void constructorRejectsShortSecret() {
        JwtProperties shortProperties = new JwtProperties("short-secret-key", ACCESS_TTL, REFRESH_TTL);
        Clock fixedClock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);

        assertThatThrownBy(() -> new JwtTokenProvider(shortProperties, fixedClock))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("JwtProperties의 accessTokenTtl이나 refreshTokenTtl이 null이거나 0 이하이면 생성 시 예외가 발생한다")
    void jwtPropertiesRejectsNullOrNonPositiveTtl() {
        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, null, REFRESH_TTL))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, Duration.ZERO, REFRESH_TTL))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, Duration.ofSeconds(-1), REFRESH_TTL))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, ACCESS_TTL, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, ACCESS_TTL, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(TEST_SECRET, ACCESS_TTL, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private JwtTokenProvider createProvider(String secret, Instant now) {
        JwtProperties properties = new JwtProperties(secret, ACCESS_TTL, REFRESH_TTL);
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        return new JwtTokenProvider(properties, fixedClock);
    }
}
