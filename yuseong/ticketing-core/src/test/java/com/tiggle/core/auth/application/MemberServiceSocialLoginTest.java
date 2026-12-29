package com.tiggle.core.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

class MemberServiceSocialLoginTest {

    private MemberRepository memberRepository;
    private MemberService memberService;

    @BeforeEach
    void setUp() {
        memberRepository = mock(MemberRepository.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        AuthTokenService authTokenService = mock(AuthTokenService.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-08T12:00:00Z"), ZoneOffset.UTC);
        memberService =
                new MemberService(memberRepository, transactionManager, authTokenService, List.of(), fixedClock);
    }

    @Test
    @DisplayName("이미 가입된 활성 회원이 있으면 새로 저장하지 않고 기존 프로필을 유지한 채 반환한다")
    void returnsExistingActiveMemberWithoutUpdatingProfile() {
        Member existing = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-1")
                .email("old@example.com")
                .name("기존이름")
                .build();
        when(memberRepository.findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-1"))
                .thenReturn(Optional.of(existing));

        MemberInfo result = memberService.findOrRegisterSocialMember(SocialMemberProfile.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-1")
                .email("new@example.com")
                .name("변경된이름")
                .build());

        assertThat(result.email()).isEqualTo("old@example.com");
        assertThat(result.name()).isEqualTo("기존이름");
        assertThat(result.role()).isEqualTo(Role.BUYER);
        verify(memberRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("활성 회원이 없으면 BUYER 권한의 신규 회원을 생성해 저장한다")
    void registersNewBuyerWhenNoActiveMemberExists() {
        when(memberRepository.findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-2"))
                .thenReturn(Optional.empty());
        when(memberRepository.saveAndFlush(any(Member.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MemberInfo result = memberService.findOrRegisterSocialMember(SocialMemberProfile.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-2")
                .email("buyer@example.com")
                .name("신규회원")
                .build());

        ArgumentCaptor<Member> savedCaptor = ArgumentCaptor.forClass(Member.class);
        verify(memberRepository).saveAndFlush(savedCaptor.capture());
        Member saved = savedCaptor.getValue();
        assertThat(saved.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(saved.getProviderId()).isEqualTo("google-2");
        assertThat(saved.getEmail()).isEqualTo("buyer@example.com");
        assertThat(saved.getName()).isEqualTo("신규회원");
        assertThat(saved.getRole()).isEqualTo(Role.BUYER);
        assertThat(result.email()).isEqualTo("buyer@example.com");
        assertThat(result.name()).isEqualTo("신규회원");
        assertThat(result.role()).isEqualTo(Role.BUYER);
    }

    @Test
    @DisplayName("동시 최초 가입 충돌로 DataIntegrityViolationException이 발생하면 활성 회원을 재조회해 복구한다")
    void recoversByRequeryingActiveMemberOnConcurrentRegistrationConflict() {
        Member concurrentlyCreated = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-race")
                .email("race@example.com")
                .name("동시가입회원")
                .build();
        when(memberRepository.findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-race"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(concurrentlyCreated));
        when(memberRepository.saveAndFlush(any(Member.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        MemberInfo result = memberService.findOrRegisterSocialMember(SocialMemberProfile.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-race")
                .email("race@example.com")
                .name("동시가입회원")
                .build());

        assertThat(result.email()).isEqualTo("race@example.com");
        assertThat(result.name()).isEqualTo("동시가입회원");
        assertThat(result.role()).isEqualTo(Role.BUYER);
    }

    @Test
    @DisplayName("충돌 후 재조회에서도 활성 회원을 찾지 못하면 원래 DataIntegrityViolationException을 전파한다")
    void rethrowsDataIntegrityViolationWhenRequeryFindsNothing() {
        DataIntegrityViolationException dbError = new DataIntegrityViolationException("unexpected constraint error");
        when(memberRepository.findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-error"))
                .thenReturn(Optional.empty());
        when(memberRepository.saveAndFlush(any(Member.class))).thenThrow(dbError);

        SocialMemberProfile profile = SocialMemberProfile.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-error")
                .email("err@example.com")
                .name("오류회원")
                .build();

        assertThatThrownBy(() -> memberService.findOrRegisterSocialMember(profile))
                .isSameAs(dbError);
    }
}
