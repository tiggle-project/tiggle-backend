package com.tiggle.core.common.error;

import java.util.List;
import lombok.Builder;
import org.springframework.http.HttpStatusCode;

/** RFC 9457 ProblemDetail 생성에 필요한 상태, 코드, 상세 메시지와 필드 오류 목록을 이름 기반으로 전달하는 값 객체입니다. */
@Builder
public record ProblemDetailSpec(
        HttpStatusCode status, String code, String detail, String instance, List<FieldErrorDetail> errors) {

    public ProblemDetailSpec {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }
}
