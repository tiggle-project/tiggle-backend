package com.tiggle.core.auth.infrastructure.oauth;

import com.tiggle.core.auth.application.AuthErrorCode;
import com.tiggle.core.auth.infrastructure.security.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

@Component
public class OAuth2LoginFailureHandler implements AuthenticationFailureHandler {

    private final ErrorResponseWriter errorResponseWriter;

    public OAuth2LoginFailureHandler(ErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        errorResponseWriter.write(response, AuthErrorCode.SOCIAL_LOGIN_FAILED);
    }
}
