package com.tiggle.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// M1-1 작업 4: 토큰 재발급과 회전(AUTH-02). Refresh Token 저장소는 Redis 컨테이너
@IntegrationTest
class TokenRefreshApiTest {

    private static final String REFRESH = "/api/v1/auth/token/refresh";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("Refresh Token으로 새 토큰 쌍을 받으면 이전 Refresh Token은 다시 쓸 수 없다")
    void refreshRotatesToken() throws Exception {
        TokenPair original = authFixture.login(authFixture.member(Role.BUYER));

        TokenPair rotated = readTokenPair(refresh(original.refreshToken()).andExpect(status().isOk()));

        assertThat(rotated.refreshToken()).isNotEqualTo(original.refreshToken());
        assertThat(rotated.accessToken()).isNotEqualTo(original.accessToken());
        // 새 Access Token으로 바로 API를 쓸 수 있음
        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(rotated)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("이미 사용한 Refresh Token이 다시 오면 그 회원의 모든 세션이 끊긴다")
    void reusedRefreshTokenRevokesAllSessions() throws Exception {
        Member member = authFixture.member(Role.BUYER);
        TokenPair otherDevice = authFixture.login(member);
        TokenPair stolen = authFixture.login(member);
        TokenPair rotated = readTokenPair(refresh(stolen.refreshToken()).andExpect(status().isOk()));

        // 1. 탈취된 옛 토큰이 다시 들어옴 → 재사용 감지
        refresh(stolen.refreshToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSED"));

        // 2. 회전으로 받은 토큰과 다른 기기의 Refresh Token도 모두 무효
        refresh(rotated.refreshToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        refresh(otherDevice.refreshToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        // 3. 이미 발급된 Access Token도 바로 거절
        for (TokenPair pair : new TokenPair[] {otherDevice, rotated}) {
            mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(pair)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("REVOKED_ACCESS_TOKEN"));
        }

        // 4. 다시 로그인하면 새 세션은 정상 동작
        TokenPair relogin = authFixture.login(member);
        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(relogin)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("위조된 토큰이나 Access Token으로는 재발급할 수 없다")
    void invalidRefreshTokenIsRejected() throws Exception {
        TokenPair tokenPair = authFixture.login(authFixture.member(Role.BUYER));

        refresh("not-a-jwt").andExpect(status().isUnauthorized());
        refresh(tokenPair.accessToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post(REFRESH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken))));
    }

    private TokenPair readTokenPair(ResultActions result) throws Exception {
        return objectMapper.readValue(result.andReturn().getResponse().getContentAsString(), TokenPair.class);
    }
}
