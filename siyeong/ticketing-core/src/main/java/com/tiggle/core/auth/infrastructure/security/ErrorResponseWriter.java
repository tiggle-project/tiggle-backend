package com.tiggle.core.auth.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.common.ErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/** 필터 단계(컨트롤러 밖)에서 나는 인증·인가 오류도 컨트롤러와 같은 JSON 모양으로 응답한다. */
@Component
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public ErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, AuthErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), new ErrorResponse(errorCode.name(), errorCode.message()));
    }
}
