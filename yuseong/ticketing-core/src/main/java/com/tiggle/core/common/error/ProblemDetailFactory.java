package com.tiggle.core.common.error;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** 전역 예외 처리기와 보안 인증/인가 실패 핸들러가 동일한 RFC 9457 응답 형식을 생성할 수 있도록 분리한 팩토리입니다. */
@Component
@RequiredArgsConstructor
public class ProblemDetailFactory {

    private final Clock clock;

    public ProblemDetail create(ErrorCode errorCode, String detail, String instance) {
        return create(errorCode, detail, instance, null);
    }

    public ProblemDetail create(ErrorCode errorCode, String detail, String instance, List<FieldErrorDetail> errors) {
        String resolvedDetail = (detail == null || detail.isBlank()) ? errorCode.getDefaultMessage() : detail;
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(errorCode.getStatus(), resolvedDetail);
        problemDetail.setType(URI.create("about:blank"));
        problemDetail.setTitle(errorCode.getStatus().getReasonPhrase());
        if (instance != null && !instance.isBlank()) {
            problemDetail.setInstance(URI.create(instance));
        }
        problemDetail.setProperty("code", errorCode.getCode());
        problemDetail.setProperty("timestamp", Instant.now(clock));
        if (errors != null && !errors.isEmpty()) {
            problemDetail.setProperty("errors", errors);
        }
        return problemDetail;
    }
}
