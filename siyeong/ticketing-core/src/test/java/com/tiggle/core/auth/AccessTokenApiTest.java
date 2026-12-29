package com.tiggle.core.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tiggle.core.auth.application.TokenPair;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.infrastructure.token.JjwtTokenProvider;
import com.tiggle.core.auth.infrastructure.token.JwtProperties;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

// M1-1 작업 3: 인증 필터와 내 정보 조회(AUTH-04)
@IntegrationTest
class AccessTokenApiTest {

    private static final String ME = "/api/v1/members/me";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    @Autowired
    private JwtProperties jwtProperties;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("유효한 Access Token으로 내 정보를 조회하면 이름, 이메일, 권한이 온다")
    void validTokenReturnsMyInfo() throws Exception {
        Member member = authFixture.member(Role.BUYER);
        TokenPair tokenPair = authFixture.login(member);

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, AuthFixture.bearer(tokenPair)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(member.getId()))
                .andExpect(jsonPath("$.name").value(member.getName()))
                .andExpect(jsonPath("$.email").value(member.getEmail()))
                .andExpect(jsonPath("$.role").value("BUYER"));
    }

    @Test
    @DisplayName("토큰이 없으면 401")
    void missingTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(ME))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("만료된 토큰이면 401")
    void expiredTokenIsUnauthorized() throws Exception {
        Member member = authFixture.member(Role.BUYER);
        // 1시간 전 시각으로 발급해 15분 수명이 이미 지난 토큰을 만듦
        Clock oneHourAgo = Clock.fixed(Instant.now().minusSeconds(3600), ZoneOffset.UTC);
        String expired = new JjwtTokenProvider(jwtProperties, oneHourAgo)
                .createAccessToken(member.getId(), UUID.randomUUID().toString(), 0L);

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("EXPIRED_ACCESS_TOKEN"));
    }

    @Test
    @DisplayName("서명이 맞지 않거나 Refresh Token을 넣으면 401")
    void invalidTokenIsUnauthorized() throws Exception {
        TokenPair tokenPair = authFixture.login(authFixture.member(Role.BUYER));

        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
        mockMvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenPair.refreshToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
    }
}
