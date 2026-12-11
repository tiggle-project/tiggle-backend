package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** 미인증 요청과 JWT 검증 실패 요청을 401 Unauthorized ProblemDetail로 응답합니다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        ErrorCode errorCode = (authException instanceof JwtAuthenticationException jwtException)
                ? jwtException.getErrorCode()
                : AuthErrorCode.AUTHENTICATION_REQUIRED;
        log.warn(
                "인증에 실패했습니다. code={}, uri={}, reason={}",
                errorCode.getCode(),
                request.getRequestURI(),
                authException.getMessage());
        errorResponseWriter.write(response, errorCode, request.getRequestURI());
    }
}
