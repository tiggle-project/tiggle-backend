package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자의 회원 권한 부여와 회수 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/admin/members")
@RequiredArgsConstructor
public class AdminMemberController implements AdminMemberControllerDocs {

    private final MemberService memberService;

    @Override
    @PatchMapping("/{memberId}/role")
    public MemberRoleResponse updateMemberRole(
            @PathVariable Long memberId, @Valid @RequestBody UpdateMemberRoleRequest request) {
        return MemberRoleResponse.from(memberService.updateMemberRole(memberId, request.role()));
    }
}
