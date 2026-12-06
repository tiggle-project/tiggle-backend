package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.common.error.ErrorCode;
import java.util.Objects;
import lombok.Getter;
import org.springframework.security.core.AuthenticationException;

/** JWT 인증 필터 단계의 세분화된 에러 코드를 AuthenticationEntryPoint로 전달하기 위한 예외입니다. */
@Getter
public class JwtAuthenticationException extends AuthenticationException {

    private final transient ErrorCode errorCode;

    public JwtAuthenticationException(ErrorCode errorCode) {
        super(Objects.requireNonNull(errorCode, "errorCode must not be null").getDefaultMessage());
        this.errorCode = errorCode;
    }

    public JwtAuthenticationException(ErrorCode errorCode, Throwable cause) {
        super(Objects.requireNonNull(errorCode, "errorCode must not be null").getDefaultMessage(), cause);
        this.errorCode = errorCode;
    }
}
