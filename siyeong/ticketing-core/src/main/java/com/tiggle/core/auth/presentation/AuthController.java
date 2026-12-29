package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.LoginMember;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.application.TokenService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final TokenService tokenService;

    public AuthController(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    // AUTH-02 토큰 재발급(회전)
    @PostMapping("/token/refresh")
    public TokenPair refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return tokenService.refresh(request.refreshToken());
    }

    // AUTH-03 로그아웃
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @AuthenticationPrincipal LoginMember loginMember, @Valid @RequestBody RefreshTokenRequest request) {
        tokenService.logout(loginMember, request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
