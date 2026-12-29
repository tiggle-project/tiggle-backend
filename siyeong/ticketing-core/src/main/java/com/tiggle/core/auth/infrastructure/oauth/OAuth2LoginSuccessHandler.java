package com.tiggle.core.auth.infrastructure.oauth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.AuthException;
import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.application.TokenService;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.infrastructure.security.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * 소셜 로그인 성공 뒤: 회원을 찾거나 BUYER로 가입시키고, 자체 토큰 쌍을 JSON으로 응답한다.
 * 가입 로직을 여기서 부르는 이유와 응답 방식은 siyeong/docs/decisions.md의 결정 1·2를 따른다.
 */
@Component
public class OAuth2LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final SocialProfileMapper socialProfileMapper;
    private final MemberService memberService;
    private final TokenService tokenService;
    private final ErrorResponseWriter errorResponseWriter;
    private final ObjectMapper objectMapper;

    public OAuth2LoginSuccessHandler(
            SocialProfileMapper socialProfileMapper,
            MemberService memberService,
            TokenService tokenService,
            ErrorResponseWriter errorResponseWriter,
            ObjectMapper objectMapper) {
        this.socialProfileMapper = socialProfileMapper;
        this.memberService = memberService;
        this.tokenService = tokenService;
        this.errorResponseWriter = errorResponseWriter;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        try {
            // 1. 제공자 속성 → 회원 찾기·가입 → 토큰 발급
            Member member =
                    memberService.findOrRegister(socialProfileMapper.map((OAuth2AuthenticationToken) authentication));
            TokenPair tokenPair = tokenService.issue(member.getId());

            // 2. 로그인 과정에서 OAuth2 state 저장에만 쓴 세션은 바로 정리
            if (request.getSession(false) != null) {
                request.getSession(false).invalidate();
            }

            response.setStatus(HttpStatus.OK.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(), tokenPair);
        } catch (AuthException e) {
            errorResponseWriter.write(response, e.errorCode());
        }
    }
}
