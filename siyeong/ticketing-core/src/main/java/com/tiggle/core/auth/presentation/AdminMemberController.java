package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberInfo;
import com.tiggle.core.auth.application.MemberService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/members")
public class AdminMemberController {

    private final MemberService memberService;

    public AdminMemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    // AUTH-06 주최자 권한 부여·회수(ADMIN 전용, 경로 규칙은 SecurityConfig)
    @PatchMapping("/{memberId}/role")
    public MemberInfo changeRole(@PathVariable Long memberId, @Valid @RequestBody RoleChangeRequest request) {
        return memberService.changeRole(memberId, request.role());
    }
}
