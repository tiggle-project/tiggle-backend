package com.tiggle.core.auth.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.common.error.ErrorCode;
import com.tiggle.core.common.error.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** Spring Security 필터 계층에서 RFC 9457 ProblemDetail 오류 응답을 직렬화하는 공용 헬퍼입니다. */
@Component
@RequiredArgsConstructor
public class SecurityErrorResponseWriter {

    private final ProblemDetailFactory problemDetailFactory;
    private final ObjectMapper objectMapper;

    public void write(HttpServletResponse response, ErrorCode errorCode, String instance) throws IOException {
        ProblemDetail problemDetail = problemDetailFactory.create(errorCode, errorCode.getDefaultMessage(), instance);
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), problemDetail);
    }
}
