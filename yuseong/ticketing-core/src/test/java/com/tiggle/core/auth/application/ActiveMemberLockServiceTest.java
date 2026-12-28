package com.tiggle.core.auth.application;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ActiveMemberLockServiceTest {

    @Mock
    private MemberRepository memberRepository;

    private ActiveMemberLockService activeMemberLockService;

    @BeforeEach
    void setUp() {
        activeMemberLockService = new ActiveMemberLockService(memberRepository);
    }

    @Test
    @DisplayName("활성 회원을 비관적 쓰기 락으로 조회하면 예외 없이 통과한다")
    void allowsActiveMemberUnderPessimisticWriteLock() {
        Member activeMember = createBuyer("google-active");
        given(memberRepository.findByIdForUpdate(10L)).willReturn(Optional.of(activeMember));

        assertThatCode(() -> activeMemberLockService.lockActiveMember(10L)).doesNotThrowAnyException();

        verify(memberRepository).findByIdForUpdate(10L);
    }

    @Test
    @DisplayName("대상 회원이 존재하지 않으면 MEMBER_NOT_FOUND 예외를 던진다")
    void throwsMemberNotFoundWhenMemberIsMissing() {
        given(memberRepository.findByIdForUpdate(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> activeMemberLockService.lockActiveMember(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("이미 탈퇴한 회원이라면 MEMBER_ALREADY_WITHDRAWN 예외를 던진다")
    void throwsMemberAlreadyWithdrawnWhenMemberIsWithdrawn() {
        Member withdrawnMember = createBuyer("google-withdrawn");
        withdrawnMember.withdraw(Instant.parse("2026-12-28T10:00:00Z"));
        given(memberRepository.findByIdForUpdate(20L)).willReturn(Optional.of(withdrawnMember));

        assertThatThrownBy(() -> activeMemberLockService.lockActiveMember(20L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);
    }

    private Member createBuyer(String providerId) {
        return Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId(providerId)
                .email(providerId + "@tiggle.dev")
                .name("테스터")
                .build();
    }
}
