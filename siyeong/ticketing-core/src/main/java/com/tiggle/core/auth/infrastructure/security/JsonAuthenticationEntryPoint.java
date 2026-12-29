package com.tiggle.core.auth.infrastructure.security;

import com.tiggle.core.auth.application.AuthErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** 인증이 필요한 경로에 인증 없이 오면 401. 토큰 오류가 있었다면 그 코드를 돌려준다. */
@Component
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ErrorResponseWriter errorResponseWriter;

    public JsonAuthenticationEntryPoint(ErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)
            throws IOException {
        Object errorCode = request.getAttribute(JwtAuthenticationFilter.ERROR_CODE_ATTRIBUTE);
        errorResponseWriter.write(
                response, errorCode instanceof AuthErrorCode code ? code : AuthErrorCode.UNAUTHORIZED);
    }
}
