package com.tiggle.core.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IssuedTokenPairTest {

    private static final Instant ISSUED_AT = Instant.parse("2026-12-07T00:00:00Z");

    @Test
    @DisplayName("ACCESS와 REFRESH 토큰으로 정상적인 IssuedTokenPair를 생성한다")
    void createsValidTokenPair() {
        IssuedToken access =
                new IssuedToken("access-jwt", TokenType.ACCESS, "jti-1", ISSUED_AT, ISSUED_AT.plusSeconds(600));
        IssuedToken refresh =
                new IssuedToken("refresh-jwt", TokenType.REFRESH, "jti-2", ISSUED_AT, ISSUED_AT.plusSeconds(1209600));

        IssuedTokenPair pair = new IssuedTokenPair(access, refresh);

        assertThat(pair.accessToken()).isEqualTo(access);
        assertThat(pair.refreshToken()).isEqualTo(refresh);
    }

    @Test
    @DisplayName("Access Token과 Refresh Token의 순서가 뒤바뀌면 예외를 발생시킨다")
    void rejectsSwappedTokenTypes() {
        IssuedToken access =
                new IssuedToken("access-jwt", TokenType.ACCESS, "jti-1", ISSUED_AT, ISSUED_AT.plusSeconds(600));
        IssuedToken refresh =
                new IssuedToken("refresh-jwt", TokenType.REFRESH, "jti-2", ISSUED_AT, ISSUED_AT.plusSeconds(1209600));

        assertThatThrownBy(() -> new IssuedTokenPair(refresh, access))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ACCESS");
    }

    @Test
    @DisplayName("refreshToken 위치에 ACCESS 토큰을 전달하면 예외를 발생시킨다")
    void rejectsAccessTokenInRefreshPosition() {
        IssuedToken access1 =
                new IssuedToken("access-1", TokenType.ACCESS, "jti-1", ISSUED_AT, ISSUED_AT.plusSeconds(600));
        IssuedToken access2 =
                new IssuedToken("access-2", TokenType.ACCESS, "jti-2", ISSUED_AT, ISSUED_AT.plusSeconds(600));

        assertThatThrownBy(() -> new IssuedTokenPair(access1, access2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("REFRESH");
    }
}
