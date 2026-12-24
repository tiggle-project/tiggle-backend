package com.tiggle.core.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RefreshTokenCookieSpecTest {

    @Test
    @DisplayName("유효한 속성으로 RefreshTokenCookieSpec을 생성한다")
    void createsValidRefreshTokenCookieSpec() {
        RefreshTokenCookieSpec spec = validSpecBuilder().build();

        assertThat(spec.name()).isEqualTo(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(spec.value()).isEqualTo("refresh-jwt-value");
        assertThat(spec.httpOnly()).isTrue();
        assertThat(spec.secure()).isTrue();
        assertThat(spec.sameSite()).isEqualTo("Lax");
        assertThat(spec.path()).isEqualTo("/api/v1/auth");
        assertThat(spec.maxAge()).isEqualTo(Duration.ofDays(14));
    }

    @Test
    @DisplayName("만료 쿠키용 빈 문자열 value와 0초 maxAge를 허용한다")
    void allowsEmptyValueAndZeroMaxAgeForExpiredCookie() {
        RefreshTokenCookieSpec spec =
                validSpecBuilder().value("").secure(false).maxAge(Duration.ZERO).build();

        assertThat(spec.value()).isEmpty();
        assertThat(spec.maxAge()).isEqualTo(Duration.ZERO);
    }

    @Test
    @DisplayName("name, sameSite, path가 null이거나 공백이면 생성을 거절한다")
    void rejectsBlankRequiredTextFields() {
        assertThatThrownBy(() -> validSpecBuilder().name(" ").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");

        assertThatThrownBy(() -> validSpecBuilder().sameSite("").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sameSite");

        assertThatThrownBy(() -> validSpecBuilder().path(null).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path");
    }

    @Test
    @DisplayName("value나 maxAge가 null이거나 maxAge가 음수이면 생성을 거절한다")
    void rejectsNullValueOrInvalidMaxAge() {
        assertThatThrownBy(() -> validSpecBuilder().value(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("value");

        assertThatThrownBy(() -> validSpecBuilder().maxAge(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("maxAge");

        assertThatThrownBy(
                        () -> validSpecBuilder().maxAge(Duration.ofSeconds(-1)).build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxAge");
    }

    private RefreshTokenCookieSpec.RefreshTokenCookieSpecBuilder validSpecBuilder() {
        return RefreshTokenCookieSpec.builder()
                .name(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME)
                .value("refresh-jwt-value")
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(Duration.ofDays(14));
    }
}
