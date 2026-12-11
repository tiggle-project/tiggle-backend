package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.domain.IssuedToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/** OAuth2 인증 성공 시 Refresh Token HttpOnly 쿠키를 발급하고 프론트엔드 콜백 URL로 302 리다이렉트하는 핸들러입니다. */
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(OAuth2Properties.class)
public class OAuth2AuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final AuthTokenService authTokenService;
    private final RefreshTokenCookieManager refreshTokenCookieManager;
    private final OAuth2Properties oauth2Properties;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof CustomOAuth2User principal)) {
            throw new IllegalStateException("예상하지 못한 OAuth2 인증 주체 타입입니다.");
        }

        IssuedToken refreshToken = authTokenService.issueRefreshToken(principal.getMemberId());
        ResponseCookie refreshCookie = refreshTokenCookieManager.createRefreshTokenCookie(refreshToken);

        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.setStatus(HttpStatus.FOUND.value());
        response.setHeader(HttpHeaders.LOCATION, oauth2Properties.redirectUri());
    }
}
