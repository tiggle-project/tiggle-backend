package com.tiggle.core.auth.application;

public class AuthException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final AuthErrorCode errorCode;

    public AuthException(AuthErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    public AuthErrorCode errorCode() {
        return errorCode;
    }
}
