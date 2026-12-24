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
    @DisplayName("value가 비어 있지 않으면 toString()에서 토큰 원문을 마스킹한다")
    void masksValueInToStringWhenValueIsPresent() {
        RefreshTokenCookieSpec spec = validSpecBuilder().build();

        assertThat(spec.toString()).doesNotContain("refresh-jwt-value").contains("value=[REDACTED]");
    }

    @Test
    @DisplayName("만료 쿠키처럼 value가 빈 문자열이면 toString()에서 마스킹하지 않고 빈 값으로 유지한다")
    void keepsEmptyValueVisibleInToStringForExpiredCookie() {
        RefreshTokenCookieSpec spec =
                validSpecBuilder().value("").maxAge(Duration.ZERO).build();

        assertThat(spec.toString()).doesNotContain("[REDACTED]").contains("value=,");
    }

    @Test
    @DisplayName("name, sameSite, path가 공백이면 생성을 거절한다")
    void rejectsBlankRequiredTextFields() {
        assertThatThrownBy(() -> validSpecBuilder().name(" ").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");

        assertThatThrownBy(() -> validSpecBuilder().sameSite("").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sameSite");

        assertThatThrownBy(() -> validSpecBuilder().path("   ").build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path");
    }

    @Test
    @DisplayName("필수 필드가 null이면 모두 NullPointerException으로 생성을 거절한다")
    void rejectsNullRequiredFieldsWithNullPointerException() {
        assertThatThrownBy(() -> validSpecBuilder().name(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("name");

        assertThatThrownBy(() -> validSpecBuilder().sameSite(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("sameSite");

        assertThatThrownBy(() -> validSpecBuilder().path(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("path");

        assertThatThrownBy(() -> validSpecBuilder().value(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("value");

        assertThatThrownBy(() -> validSpecBuilder().maxAge(null).build())
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("maxAge");
    }

    @Test
    @DisplayName("maxAge가 음수이면 IllegalArgumentException으로 생성을 거절한다")
    void rejectsNegativeMaxAge() {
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
