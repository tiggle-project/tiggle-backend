package com.tiggle.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.auth.application.TokenClaims;
import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.application.TokenProvider;
import com.tiggle.core.auth.application.TokenType;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

// M1-1 작업 5: 로그아웃과 블랙리스트(AUTH-03)
@IntegrationTest
class LogoutApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TokenProvider tokenProvider;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("로그아웃하면 같은 Access Token은 401, Refresh Token도 더 이상 쓸 수 없다")
    void logoutBlacklistsAccessTokenAndDeletesRefreshToken() throws Exception {
        TokenPair tokenPair = authFixture.login(authFixture.member(Role.BUYER));
        String body = objectMapper.writeValueAsString(Map.of("refreshToken", tokenPair.refreshToken()));

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(tokenPair))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());

        // 1. 블랙리스트에 올라간 Access Token은 거절
        mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(tokenPair)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REVOKED_ACCESS_TOKEN"));

        // 2. 블랙리스트 항목은 Access Token의 남은 수명(15분 이하)만큼만 남음
        TokenClaims access = tokenProvider.parse(tokenPair.accessToken(), TokenType.ACCESS);
        Long ttl = redisTemplate.getExpire("auth:bl:" + access.jti());
        assertThat(ttl).isPositive().isLessThanOrEqualTo(15 * 60L);

        // 3. 지운 Refresh Token으로는 재발급 불가
        mockMvc.perform(post("/api/v1/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    @DisplayName("로그인하지 않으면 로그아웃할 수 없다")
    void logoutRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }
}
