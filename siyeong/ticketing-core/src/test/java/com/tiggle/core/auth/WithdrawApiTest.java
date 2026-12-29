package com.tiggle.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.infrastructure.oauth.OAuth2LoginSuccessHandler;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

// M1-1 작업 8: 회원 탈퇴(AUTH-05). 탈퇴 조건 정책은 siyeong/docs/decisions.md
@IntegrationTest
class WithdrawApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private OAuth2LoginSuccessHandler successHandler;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("탈퇴하면 WITHDRAWN 상태가 되고 남은 토큰과 같은 소셜 계정의 재로그인이 모두 막힌다")
    void withdrawnMemberCannotUseTokensOrLogInAgain() throws Exception {
        Member member = authFixture.member(Role.ORGANIZER);
        TokenPair tokenPair = authFixture.login(member);

        mockMvc.perform(delete("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(tokenPair)))
                .andExpect(status().isNoContent());

        // 1. 행은 남고 상태와 탈퇴 시각이 기록됨
        Member withdrawn = memberRepository.findById(member.getId()).orElseThrow();
        assertThat(withdrawn.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(withdrawn.getWithdrawnAt()).isNotNull();

        // 2. 쓰던 Access Token과 Refresh Token은 더 이상 쓸 수 없음
        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(tokenPair)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("refreshToken", tokenPair.refreshToken()))))
                .andExpect(status().isUnauthorized());

        // 3. 같은 Google 계정으로 다시 로그인하면 403
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(
                new MockHttpServletRequest(),
                response,
                SocialLoginIntegrationTest.googleAuthentication(
                        member.getProviderId(), member.getEmail(), member.getName()));
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("WITHDRAWN_MEMBER");
        assertThat(memberRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("로그인하지 않으면 탈퇴할 수 없다")
    void withdrawRequiresAuthentication() throws Exception {
        mockMvc.perform(delete("/api/v1/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
