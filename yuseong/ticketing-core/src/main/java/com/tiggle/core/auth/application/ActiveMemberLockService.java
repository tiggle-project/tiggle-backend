package com.tiggle.core.auth.application;

import com.tiggle.core.auth.api.ActiveMemberLockPort;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.common.error.BusinessException;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 탈퇴와 타 도메인의 쓰기 흐름을 직렬화하기 위해 회원 행을 잠그고 활성 상태를 검증하는 공개 창구 구현 서비스입니다. */
@Service
@RequiredArgsConstructor
public class ActiveMemberLockService implements ActiveMemberLockPort {

    private final MemberRepository memberRepository;

    @Override
    @Transactional
    public void lockActiveMember(Long memberId) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Member member = memberRepository
                .findByIdForUpdate(memberId)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));
        member.validateActive();
    }
}
