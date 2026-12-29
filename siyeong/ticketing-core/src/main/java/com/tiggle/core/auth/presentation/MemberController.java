package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.LoginMember;
import com.tiggle.core.auth.application.MemberInfo;
import com.tiggle.core.auth.application.MemberService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/members")
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    // AUTH-04 내 정보 조회
    @GetMapping("/me")
    public MemberInfo me(@AuthenticationPrincipal LoginMember loginMember) {
        return memberService.getMe(loginMember.memberId());
    }

    // AUTH-05 회원 탈퇴. 진행 중인 예약 검사는 M1-3, 탈퇴 이벤트 발행은 M3-2에서 연결
    @DeleteMapping("/me")
    public ResponseEntity<Void> withdraw(@AuthenticationPrincipal LoginMember loginMember) {
        memberService.withdraw(loginMember);
        return ResponseEntity.noContent().build();
    }
}
