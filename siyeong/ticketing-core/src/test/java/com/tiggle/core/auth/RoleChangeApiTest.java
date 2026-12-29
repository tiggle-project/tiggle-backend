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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// M1-1 작업 7: 권한 부여와 회수(AUTH-06)
@IntegrationTest
class RoleChangeApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthFixture authFixture;

    private String adminToken;

    @BeforeEach
    void setUp() {
        adminToken = AuthFixture.bearer(authFixture.login(authFixture.member(Role.ADMIN)));
    }

    @AfterEach
    void tearDown() {
        authFixture.clear();
    }

    @Test
    @DisplayName("관리자가 주최자 권한을 주거나 회수하면 그 회원의 다음 요청부터 바뀐 권한이 적용된다")
    void roleChangeAppliesFromNextRequest() throws Exception {
        Member member = authFixture.member(Role.BUYER);
        String memberToken = AuthFixture.bearer(authFixture.login(member));

        // 1. 부여 전: 주최자 경로 403
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, memberToken))
                .andExpect(status().isForbidden());

        // 2. 부여 후: 같은 토큰으로 바로 통과
        changeRole(member.getId(), "ORGANIZER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORGANIZER"));
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, memberToken))
                .andExpect(status().isOk());

        // 3. 회수 후: 다시 403
        changeRole(member.getId(), "BUYER").andExpect(status().isOk());
        mockMvc.perform(get(TestOrganizerController.PATH).header(HttpHeaders.AUTHORIZATION, memberToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자 권한은 API로 줄 수 없고, 관리자의 권한도 바꿀 수 없다")
    void adminRoleIsNotAssignable() throws Exception {
        Member buyer = authFixture.member(Role.BUYER);
        Member otherAdmin = authFixture.member(Role.ADMIN);

        changeRole(buyer.getId(), "ADMIN")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ASSIGNABLE"));
        changeRole(otherAdmin.getId(), "BUYER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_ASSIGNABLE"));
    }

    @Test
    @DisplayName("없는 회원이면 404, 권한 값이 틀리면 400")
    void unknownMemberOrInvalidRole() throws Exception {
        changeRole(Long.MAX_VALUE, "ORGANIZER")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        changeRole(authFixture.member(Role.BUYER).getId(), "SUPERUSER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private ResultActions changeRole(Long memberId, String role) throws Exception {
        return mockMvc.perform(patch("/api/v1/admin/members/" + memberId + "/role")
                .header(HttpHeaders.AUTHORIZATION, adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"" + role + "\"}"));
    }
}
