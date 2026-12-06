package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** 인증은 통과했으나 경로별 필요 권한이 부족한 요청을 403 Forbidden ProblemDetail로 응답합니다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityErrorResponseWriter errorResponseWriter;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        ErrorCode errorCode = AuthErrorCode.ACCESS_DENIED;
        log.warn("접근 권한이 부족합니다. code={}, uri={}", errorCode.getCode(), request.getRequestURI());
        errorResponseWriter.write(response, errorCode, request.getRequestURI());
    }
}
