package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원 정보 조회 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController implements MemberControllerDocs {

    private final MemberService memberService;

    @Override
    @GetMapping("/me")
    public MemberMeResponse getMyInfo(@AuthenticationPrincipal AuthenticatedMember authenticatedMember) {
        return MemberMeResponse.from(memberService.getMyInfo(authenticatedMember.memberId()));
    }
}
