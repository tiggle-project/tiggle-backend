package com.tiggle.core.auth.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.IssuedToken;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.auth.presentation.TokenResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/** OAuth2 인증 성공 시 JWT 토큰 쌍을 발급하고 Access Token JSON과 Refresh Token 쿠키를 반환하는 핸들러입니다. */
@Component
@RequiredArgsConstructor
public class OAuth2AuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final AuthTokenService authTokenService;
    private final RefreshTokenCookieManager refreshTokenCookieManager;
    private final ObjectMapper objectMapper;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        if (!(authentication.getPrincipal() instanceof CustomOAuth2User principal)) {
            throw new IllegalStateException("예상하지 못한 OAuth2 인증 주체 타입입니다.");
        }

        IssuedTokenPair tokenPair = authTokenService.issueTokens(principal.getMemberId());
        IssuedToken refreshToken = tokenPair.refreshToken();
        Duration refreshTtl = Duration.between(refreshToken.issuedAt(), refreshToken.expiresAt());
        ResponseCookie refreshCookie =
                refreshTokenCookieManager.createRefreshTokenCookie(refreshToken.token(), refreshTtl);

        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), TokenResponse.bearer(tokenPair.accessToken()));
    }
}
