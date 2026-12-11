package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

/** OAuth2 소셜 로그인 실패 시 RFC 9457 401 ProblemDetail 응답을 반환하는 핸들러입니다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2AuthenticationFailureHandler implements AuthenticationFailureHandler {

    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        log.warn("OAuth2 소셜 로그인 인증에 실패했습니다. uri={}, reason={}", request.getRequestURI(), exception.getMessage());
        errorResponseWriter.write(response, AuthErrorCode.OAUTH2_AUTHENTICATION_FAILED, request.getRequestURI());
    }
}
