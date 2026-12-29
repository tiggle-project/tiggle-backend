package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final TokenService tokenService;
    private final Clock clock;

    public MemberService(MemberRepository memberRepository, TokenService tokenService, Clock clock) {
        this.memberRepository = memberRepository;
        this.tokenService = tokenService;
        this.clock = clock;
    }

    // 1. 소셜 계정으로 회원을 찾고, 없으면 BUYER로 가입. 탈퇴한 계정은 다시 로그인할 수 없음
    public Member findOrRegister(SocialProfile profile) {
        Member member = memberRepository
                .findByProviderAndProviderId(profile.provider(), profile.providerId())
                .orElseGet(() -> register(profile));
        if (!member.isActive()) {
            throw new AuthException(AuthErrorCode.WITHDRAWN_MEMBER);
        }
        return member;
    }

    @Transactional(readOnly = true)
    public MemberInfo getMe(Long memberId) {
        return MemberInfo.from(findActive(memberId));
    }

    // 2. 관리자의 주최자 권한 부여·회수. 관리자 권한은 API로 주지 않음(주최자 승인 정책: siyeong/docs/decisions.md)
    @Transactional
    public MemberInfo changeRole(Long memberId, Role newRole) {
        if (newRole == Role.ADMIN) {
            throw new AuthException(AuthErrorCode.ROLE_NOT_ASSIGNABLE);
        }
        Member member = findActive(memberId);
        if (member.getRole() == Role.ADMIN) {
            throw new AuthException(AuthErrorCode.ROLE_NOT_ASSIGNABLE);
        }
        member.changeRole(newRole);
        return MemberInfo.from(member);
    }

    // 3. 탈퇴: 상태를 WITHDRAWN으로 바꾸고 모든 세션과 지금 쓰는 Access Token을 끊음
    @Transactional
    public void withdraw(LoginMember loginMember) {
        Member member = findActive(loginMember.memberId());
        member.withdraw(Instant.now(clock));
        tokenService.revokeAllSessions(member.getId());
        tokenService.blacklistAccessToken(loginMember);
    }

    private Member findActive(Long memberId) {
        Member member = memberRepository
                .findById(memberId)
                .orElseThrow(() -> new AuthException(AuthErrorCode.MEMBER_NOT_FOUND));
        if (!member.isActive()) {
            throw new AuthException(AuthErrorCode.MEMBER_NOT_FOUND);
        }
        return member;
    }

    private Member register(SocialProfile profile) {
        try {
            // 같은 계정의 첫 로그인이 동시에 두 번 오면 유일 제약이 하나를 막고, 막힌 쪽은 먼저 저장된 회원을 다시 읽음
            return memberRepository.saveAndFlush(
                    Member.registerBuyer(profile.provider(), profile.providerId(), profile.email(), profile.name()));
        } catch (DataIntegrityViolationException e) {
            return memberRepository
                    .findByProviderAndProviderId(profile.provider(), profile.providerId())
                    .orElseThrow(() -> e);
        }
    }
}
