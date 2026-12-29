package com.tiggle.core.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.tiggle.core.auth.api.MemberWithdrawalGuard;
import com.tiggle.core.auth.domain.AssignableRole;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class MemberServiceRoleAndWithdrawalTest {

    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private AuthTokenService authTokenService;

    @Mock
    private MemberWithdrawalGuard memberWithdrawalGuard;

    private MemberService memberService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        memberService = new MemberService(
                memberRepository, transactionManager, authTokenService, List.of(memberWithdrawalGuard), fixedClock);
    }

    @Test
    @DisplayName("일반 회원에게 ORGANIZER 권한을 부여하면 역할이 ORGANIZER로 변경된다")
    void grantsOrganizerRoleToBuyer() {
        Member buyer = createBuyer(10L);
        given(memberRepository.findById(10L)).willReturn(Optional.of(buyer));

        MemberRoleResult updated = memberService.updateMemberRole(10L, AssignableRole.ORGANIZER);

        assertThat(updated.role()).isEqualTo(Role.ORGANIZER);
    }

    @Test
    @DisplayName("주최자 회원의 권한을 BUYER로 회수하면 역할이 BUYER로 복원된다")
    void revokesOrganizerRoleBackToBuyer() {
        Member organizer = createBuyer(11L);
        organizer.grantOrganizer();
        given(memberRepository.findById(11L)).willReturn(Optional.of(organizer));

        MemberRoleResult updated = memberService.updateMemberRole(11L, AssignableRole.BUYER);

        assertThat(updated.role()).isEqualTo(Role.BUYER);
    }

    @Test
    @DisplayName("이미 동일한 역할을 가진 회원에게 권한 변경을 요청해도 멱등하게 성공한다")
    void updatesMemberRoleIdempotentlyWhenRoleIsUnchanged() {
        Member organizer = createBuyer(12L);
        organizer.grantOrganizer();
        given(memberRepository.findById(12L)).willReturn(Optional.of(organizer));

        MemberRoleResult updated = memberService.updateMemberRole(12L, AssignableRole.ORGANIZER);

        assertThat(updated.role()).isEqualTo(Role.ORGANIZER);
    }

    @Test
    @DisplayName("존재하지 않는 회원의 권한 변경을 요청하면 MEMBER_NOT_FOUND 예외를 던진다")
    void throwsMemberNotFoundWhenUpdatingRoleOfUnknownMember() {
        given(memberRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.updateMemberRole(999L, AssignableRole.ORGANIZER))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    @DisplayName("관리자 계정의 권한 변경을 요청하면 ADMIN_ROLE_CHANGE_NOT_ALLOWED 예외를 던진다")
    void throwsConflictWhenUpdatingRoleOfAdmin() {
        Member admin = createAdmin(1L);
        given(memberRepository.findById(1L)).willReturn(Optional.of(admin));

        assertThatThrownBy(() -> memberService.updateMemberRole(1L, AssignableRole.BUYER))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_ROLE_CHANGE_NOT_ALLOWED);
    }

    @Test
    @DisplayName("탈퇴한 회원의 권한 변경을 요청하면 WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED 예외를 던진다")
    void throwsConflictWhenUpdatingRoleOfWithdrawnMember() {
        Member withdrawn = createBuyer(13L);
        withdrawn.withdraw(NOW.minusSeconds(60));
        given(memberRepository.findById(13L)).willReturn(Optional.of(withdrawn));

        assertThatThrownBy(() -> memberService.updateMemberRole(13L, AssignableRole.ORGANIZER))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);
    }

    @Test
    @DisplayName("회원 탈퇴 시 DB 논리 삭제 트랜잭션을 먼저 커밋한 뒤 트랜잭션 밖에서 전체 토큰을 무효화한다")
    void commitsWithdrawalTransactionBeforeRevokingAllTokens() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        Member buyer = createBuyer(20L);
        given(memberRepository.findByIdForUpdate(20L)).willReturn(Optional.of(buyer));
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(20L, Role.BUYER, "at-jti-20", NOW.plusSeconds(300));

        memberService.withdrawMe(authenticatedMember);

        assertThat(buyer.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(buyer.getWithdrawnAt()).isEqualTo(NOW);

        InOrder inOrder = inOrder(memberWithdrawalGuard, transactionManager, authTokenService);
        inOrder.verify(memberWithdrawalGuard).validateWithdrawable(20L);
        inOrder.verify(transactionManager).commit(txStatus);
        inOrder.verify(authTokenService).revokeAllTokens(authenticatedMember);
    }

    @Test
    @DisplayName("주최자 회원도 탈퇴할 수 있으며 논리 삭제와 토큰 무효화가 모두 수행된다")
    void withdrawsOrganizerSuccessfully() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        Member organizer = createBuyer(21L);
        organizer.grantOrganizer();
        given(memberRepository.findByIdForUpdate(21L)).willReturn(Optional.of(organizer));
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(21L, Role.ORGANIZER, "at-jti-21", NOW.plusSeconds(300));

        memberService.withdrawMe(authenticatedMember);

        assertThat(organizer.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(organizer.getWithdrawnAt()).isEqualTo(NOW);
        verify(memberWithdrawalGuard).validateWithdrawable(21L);
        verify(authTokenService).revokeAllTokens(authenticatedMember);
    }

    @Test
    @DisplayName("관리자 계정이 탈퇴를 시도하면 ADMIN_WITHDRAWAL_NOT_ALLOWED 예외를 던지고 토큰 무효화를 호출하지 않는다")
    void throwsConflictAndSkipsTokenRevocationWhenAdminAttemptsWithdrawal() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        Member admin = createAdmin(1L);
        given(memberRepository.findByIdForUpdate(1L)).willReturn(Optional.of(admin));
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(1L, Role.ADMIN, "at-jti-admin", NOW.plusSeconds(300));

        assertThatThrownBy(() -> memberService.withdrawMe(authenticatedMember))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_WITHDRAWAL_NOT_ALLOWED);

        verify(memberWithdrawalGuard, never()).validateWithdrawable(any());
        verify(transactionManager).rollback(txStatus);
        verify(authTokenService, never()).revokeAllTokens(any());
    }

    @Test
    @DisplayName("이미 탈퇴한 회원이 탈퇴를 시도하면 MEMBER_ALREADY_WITHDRAWN 예외를 던지고 토큰 무효화를 호출하지 않는다")
    void throwsConflictAndSkipsTokenRevocationWhenMemberAlreadyWithdrawn() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        Member withdrawn = createBuyer(22L);
        withdrawn.withdraw(NOW.minusSeconds(120));
        given(memberRepository.findByIdForUpdate(22L)).willReturn(Optional.of(withdrawn));
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(22L, Role.BUYER, "at-jti-22", NOW.plusSeconds(300));

        assertThatThrownBy(() -> memberService.withdrawMe(authenticatedMember))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);

        verify(memberWithdrawalGuard, never()).validateWithdrawable(any());
        verify(transactionManager).rollback(txStatus);
        verify(authTokenService, never()).revokeAllTokens(any());
    }

    @Test
    @DisplayName("존재하지 않는 회원이 탈퇴를 시도하면 MEMBER_NOT_FOUND 예외를 던지고 토큰 무효화를 호출하지 않는다")
    void throwsMemberNotFoundAndSkipsTokenRevocationWhenMemberMissing() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);
        given(memberRepository.findByIdForUpdate(999L)).willReturn(Optional.empty());
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(999L, Role.BUYER, "at-jti-999", NOW.plusSeconds(300));

        assertThatThrownBy(() -> memberService.withdrawMe(authenticatedMember))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_NOT_FOUND);

        verify(memberWithdrawalGuard, never()).validateWithdrawable(any());
        verify(transactionManager).rollback(txStatus);
        verify(authTokenService, never()).revokeAllTokens(any());
    }

    @Test
    @DisplayName("탈퇴 가드 중 하나라도 예외를 던지면 회원 상태를 변경하지 않고 트랜잭션을 롤백하며 토큰 무효화를 건너뛴다")
    void rollsBackAndKeepsMemberActiveWhenWithdrawalGuardThrows() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        MemberWithdrawalGuard passingGuard = mock(MemberWithdrawalGuard.class);
        MemberWithdrawalGuard blockingGuard = mock(MemberWithdrawalGuard.class);
        MemberService serviceWithMultipleGuards = new MemberService(
                memberRepository,
                transactionManager,
                authTokenService,
                List.of(passingGuard, blockingGuard),
                Clock.fixed(NOW, ZoneOffset.UTC));

        Member buyer = createBuyer(24L);
        given(memberRepository.findByIdForUpdate(24L)).willReturn(Optional.of(buyer));
        BusinessException guardException = new BusinessException(CommonErrorCode.INVALID_INPUT, "탈퇴 차단 사유");
        doThrow(guardException).when(blockingGuard).validateWithdrawable(24L);
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(24L, Role.BUYER, "at-jti-24", NOW.plusSeconds(300));

        assertThatThrownBy(() -> serviceWithMultipleGuards.withdrawMe(authenticatedMember))
                .isSameAs(guardException);

        assertThat(buyer.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(buyer.getWithdrawnAt()).isNull();
        verify(passingGuard).validateWithdrawable(24L);
        verify(blockingGuard).validateWithdrawable(24L);
        verify(transactionManager).rollback(txStatus);
        verify(authTokenService, never()).revokeAllTokens(any());
    }

    @Test
    @DisplayName("DB 탈퇴 커밋 이후 Redis 토큰 무효화가 실패해도 예외를 전파하지 않고 탈퇴를 정상 완료한다")
    void completesWithdrawalNormallyWhenTokenRevocationFailsAfterCommit() {
        SimpleTransactionStatus txStatus = new SimpleTransactionStatus();
        given(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .willReturn(txStatus);

        Member buyer = createBuyer(23L);
        given(memberRepository.findByIdForUpdate(23L)).willReturn(Optional.of(buyer));
        AuthenticatedMember authenticatedMember =
                new AuthenticatedMember(23L, Role.BUYER, "at-jti-23", NOW.plusSeconds(300));
        doThrow(new RuntimeException("Redis connection refused"))
                .when(authTokenService)
                .revokeAllTokens(authenticatedMember);

        assertThatCode(() -> memberService.withdrawMe(authenticatedMember)).doesNotThrowAnyException();

        assertThat(buyer.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        verify(transactionManager).commit(txStatus);
    }

    private Member createBuyer(Long id) {
        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-" + id)
                .email("user" + id + "@tiggle.dev")
                .name("테스터")
                .build();
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    private Member createAdmin(Long id) {
        Member admin = Member.adminBuilder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-admin-" + id)
                .email("admin" + id + "@tiggle.dev")
                .name("관리자")
                .build();
        ReflectionTestUtils.setField(admin, "id", id);
        return admin;
    }
}
