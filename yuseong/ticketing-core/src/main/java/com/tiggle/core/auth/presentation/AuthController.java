package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.AuthTokenService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.IssuedTokenPair;
import com.tiggle.core.common.error.BusinessException;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 토큰 재발급과 로그아웃 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController implements AuthControllerDocs {

    private final AuthTokenService authTokenService;
    private final RefreshTokenCookieProvider refreshTokenCookieProvider;

    @Override
    @PostMapping("/token/refresh")
    public TokenResponse refreshTokens(
            @CookieValue(name = RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME, required = false)
                    String refreshToken,
            HttpServletResponse response) {
        try {
            IssuedTokenPair tokenPair = authTokenService.refreshTokens(refreshToken);
            ResponseCookie refreshCookie = RefreshTokenResponseCookieMapper.toResponseCookie(
                    refreshTokenCookieProvider.createRefreshTokenCookie(tokenPair.refreshToken()));
            response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
            return TokenResponse.bearer(tokenPair.accessToken());
        } catch (BusinessException ex) {
            ResponseCookie expiredCookie = RefreshTokenResponseCookieMapper.toResponseCookie(
                    refreshTokenCookieProvider.expireRefreshTokenCookie());
            response.addHeader(HttpHeaders.SET_COOKIE, expiredCookie.toString());
            throw ex;
        }
    }

    @Override
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @AuthenticationPrincipal AuthenticatedMember authenticatedMember,
            @CookieValue(name = RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME, required = false)
                    String refreshToken) {
        authTokenService.logout(authenticatedMember, refreshToken);
        ResponseCookie expiredCookie = RefreshTokenResponseCookieMapper.toResponseCookie(
                refreshTokenCookieProvider.expireRefreshTokenCookie());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
                .build();
    }
}
