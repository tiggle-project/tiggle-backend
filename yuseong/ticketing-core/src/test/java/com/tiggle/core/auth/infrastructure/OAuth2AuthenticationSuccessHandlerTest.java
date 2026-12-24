package com.tiggle.core.auth.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.TokenType;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

@ExtendWith(MockitoExtension.class)
class OAuth2AuthenticationSuccessHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-24T05:00:00Z");

    @Mock
    private AuthTokenService authTokenService;

    @Mock
    private RefreshTokenCookieProvider refreshTokenCookieProvider;

    private OAuth2AuthenticationSuccessHandler handler;

    @BeforeEach
    void setUp() {
        handler = new OAuth2AuthenticationSuccessHandler(
                authTokenService, refreshTokenCookieProvider, new OAuth2Properties("https://tiggle.example/callback"));
    }

    @Test
    @DisplayName("쿠키 명세가 null이면 명확한 메시지의 NullPointerException을 던진다")
    void throwsNullPointerExceptionWithMessageWhenCookieSpecIsNull() {
        IssuedToken refreshToken =
                new IssuedToken("refresh-jwt-value", TokenType.REFRESH, "rt-jti-1", NOW, NOW.plus(Duration.ofDays(14)));
        CustomOAuth2User principal = new CustomOAuth2User(1L, Role.BUYER, Map.of("sub", "google-123"));
        Authentication authentication =
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        given(authTokenService.issueRefreshToken(1L)).willReturn(refreshToken);
        given(refreshTokenCookieProvider.createRefreshTokenCookie(refreshToken)).willReturn(null);

        assertThatThrownBy(() -> handler.onAuthenticationSuccess(request, response, authentication))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("spec must not be null");
    }
}
