package com.tiggle.core.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MemberTest {

    @Test
    @DisplayName("신규 생성된 회원의 기본 역할은 BUYER이고 기본 상태는 ACTIVE이다")
    void createSetsDefaultBuyerRoleAndActiveStatus() {
        Member member = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-sub-123")
                .email("buyer@tiggle.io")
                .name("김티글")
                .build();

        assertThat(member.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(member.getProviderId()).isEqualTo("google-sub-123");
        assertThat(member.getEmail()).isEqualTo("buyer@tiggle.io");
        assertThat(member.getName()).isEqualTo("김티글");
        assertThat(member.getRole()).isEqualTo(Role.BUYER);
        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    @DisplayName("주최자 권한을 부여하면 ORGANIZER로 변경되고 회수하면 BUYER로 복원된다")
    void grantAndRevokeOrganizerChangesRole() {
        Member member = createBuyer();

        member.grantOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.ORGANIZER);

        member.revokeOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.BUYER);
    }

    @Test
    @DisplayName("이미 같은 역할인 회원에게 권한 부여와 회수를 다시 호출해도 멱등하게 유지된다")
    void grantAndRevokeOrganizerAreIdempotent() {
        Member member = createBuyer();

        member.revokeOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.BUYER);

        member.grantOrganizer();
        member.grantOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.ORGANIZER);
    }

    @Test
    @DisplayName("ADMIN 회원의 권한을 변경하려 하면 도메인 예외가 발생한다")
    void roleChangeForAdminThrowsBusinessException() {
        Member admin = createAdmin();

        assertThatThrownBy(admin::grantOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_ROLE_CHANGE_NOT_ALLOWED);

        assertThatThrownBy(admin::revokeOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_ROLE_CHANGE_NOT_ALLOWED);
    }

    @Test
    @DisplayName("회원을 탈퇴 처리하면 상태가 WITHDRAWN으로 변경되고 탈퇴 시각이 기록된다")
    void withdrawMarksMemberWithdrawnAndRecordsTimestamp() {
        Member member = createBuyer();
        Instant withdrawnAt = Instant.parse("2026-12-04T06:00:00Z");

        member.withdraw(withdrawnAt);

        assertThat(member.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(member.getWithdrawnAt()).isEqualTo(withdrawnAt);
    }

    @Test
    @DisplayName("이미 탈퇴한 회원을 다시 탈퇴 처리하면 도메인 예외가 발생한다")
    void withdrawAlreadyWithdrawnMemberThrowsBusinessException() {
        Member member = createBuyer();
        Instant withdrawnAt = Instant.parse("2026-12-04T06:00:00Z");
        member.withdraw(withdrawnAt);

        assertThatThrownBy(() -> member.withdraw(Instant.parse("2026-12-04T07:00:00Z")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);
    }

    @Test
    @DisplayName("탈퇴 가능 여부를 검증할 때 활성 일반 회원과 주최자는 통과하고 관리자와 기탈퇴 회원은 예외가 발생한다")
    void validateWithdrawableChecksRoleAndStatusWithoutMutatingState() {
        Member buyer = createBuyer();
        Member organizer = createBuyer();
        organizer.grantOrganizer();
        Member admin = createAdmin();
        Member withdrawn = createBuyer();
        withdrawn.withdraw(Instant.parse("2026-12-04T06:00:00Z"));

        buyer.validateWithdrawable();
        organizer.validateWithdrawable();
        assertThat(buyer.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(buyer.getWithdrawnAt()).isNull();

        assertThatThrownBy(admin::validateWithdrawable)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_WITHDRAWAL_NOT_ALLOWED);

        assertThatThrownBy(withdrawn::validateWithdrawable)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);
    }

    @Test
    @DisplayName("ADMIN 회원을 탈퇴 처리하면 도메인 예외가 발생한다")
    void withdrawAdminThrowsBusinessException() {
        Member admin = createAdmin();

        assertThatThrownBy(() -> admin.withdraw(Instant.parse("2026-12-04T06:00:00Z")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.ADMIN_WITHDRAWAL_NOT_ALLOWED);
    }

    @Test
    @DisplayName("탈퇴한 회원의 권한을 변경하려 하면 도메인 예외가 발생한다")
    void roleChangeForWithdrawnMemberThrowsBusinessException() {
        Member member = createBuyer();
        member.withdraw(Instant.parse("2026-12-04T06:00:00Z"));

        assertThatThrownBy(member::grantOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);

        assertThatThrownBy(member::revokeOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);
    }

    private Member createBuyer() {
        return Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-sub-123")
                .email("buyer@tiggle.io")
                .name("김티글")
                .build();
    }

    private Member createAdmin() {
        return Member.adminBuilder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-admin-1")
                .email("admin@tiggle.io")
                .name("관리자")
                .build();
    }
}
