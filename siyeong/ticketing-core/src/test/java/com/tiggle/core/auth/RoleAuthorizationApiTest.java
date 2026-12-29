package com.tiggle.core.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.support.AuthFixture;
import com.tiggle.core.support.IntegrationTest;
import com.tiggle.core.support.TestOrganizerController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

// M1-1 작업 6: 경로별 권한 검사(AUTH-07)
@IntegrationTest
class RoleAuthorizationApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("주최자 경로는 ORGANIZER만 통과하고 BUYER·ADMIN은 403")
    void organizerPathRequiresOrganizerRole() throws Exception {
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, tokenOf(Role.ORGANIZER)))
                .andExpect(status().isOk());
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, tokenOf(Role.BUYER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, tokenOf(Role.ADMIN)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자 경로는 ADMIN만 통과하고 BUYER·ORGANIZER는 403")
    void adminPathRequiresAdminRole() throws Exception {
        Member target = authFixture.member(Role.BUYER);
        String path = "/api/v1/admin/members/" + target.getId() + "/role";
        String body = "{\"role\":\"ORGANIZER\"}";

        for (Role role : new Role[] {Role.BUYER, Role.ORGANIZER}) {
            mockMvc.perform(patch(path)
                            .header(HttpHeaders.AUTHORIZATION, tokenOf(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(patch(path)
                        .header(HttpHeaders.AUTHORIZATION, tokenOf(Role.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("공통 회원 경로는 권한과 상관없이 로그인만 하면 통과하고, 로그인하지 않으면 401")
    void memberPathRequiresAuthenticationOnly() throws Exception {
        for (Role role : Role.values()) {
            mockMvc.perform(get("/api/v1/members/me").header(HttpHeaders.AUTHORIZATION, tokenOf(role)))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get(TestOrganizerController.PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/members/1/role")).andExpect(status().isUnauthorized());
    }

    private String tokenOf(Role role) {
        return AuthFixture.bearer(authFixture.login(authFixture.member(role)));
    }
}
