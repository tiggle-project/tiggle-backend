package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.auth.application.AuthException;
import com.tiggle.core.common.ErrorResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackages = "com.tiggle.core.auth")
public class AuthExceptionHandler {

    @ExceptionHandler(AuthException.class)
    public ResponseEntity<ErrorResponse> handleAuthException(AuthException e) {
        return toResponse(e.errorCode());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ErrorResponse> handleInvalidRequest(Exception e) {
        return toResponse(AuthErrorCode.INVALID_REQUEST);
    }

    private static ResponseEntity<ErrorResponse> toResponse(AuthErrorCode errorCode) {
        return ResponseEntity.status(errorCode.status()).body(new ErrorResponse(errorCode.name(), errorCode.message()));
    }
}
