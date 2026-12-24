package com.tiggle.core.auth.presentation;

import com.tiggle.core.auth.application.MemberService;
import com.tiggle.core.auth.application.RefreshTokenCookieProvider;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원 정보 조회와 회원 탈퇴 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController implements MemberControllerDocs {

    private final MemberService memberService;
    private final RefreshTokenCookieProvider refreshTokenCookieProvider;

    @Override
    @GetMapping("/me")
    public MemberMeResponse getMyInfo(@AuthenticationPrincipal AuthenticatedMember authenticatedMember) {
        return MemberMeResponse.from(memberService.getMyInfo(authenticatedMember.memberId()));
    }

    @Override
    @DeleteMapping("/me")
    public ResponseEntity<Void> withdrawMe(@AuthenticationPrincipal AuthenticatedMember authenticatedMember) {
        memberService.withdrawMe(authenticatedMember);
        ResponseCookie expiredCookie = RefreshTokenResponseCookieMapper.toResponseCookie(
                refreshTokenCookieProvider.expireRefreshTokenCookie());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
                .build();
    }
}
