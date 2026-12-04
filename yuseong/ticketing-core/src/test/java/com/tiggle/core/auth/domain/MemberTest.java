package com.tiggle.core.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MemberTest {

    @Test
    void 신규_생성된_회원의_기본_역할은_BUYER이고_기본_상태는_ACTIVE이다() {
        Member member = Member.create(SocialProvider.GOOGLE, "google-sub-123", "buyer@tiggle.io", "김티글");

        assertThat(member.getProvider()).isEqualTo(SocialProvider.GOOGLE);
        assertThat(member.getProviderId()).isEqualTo("google-sub-123");
        assertThat(member.getEmail()).isEqualTo("buyer@tiggle.io");
        assertThat(member.getName()).isEqualTo("김티글");
        assertThat(member.getRole()).isEqualTo(Role.BUYER);
        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(member.getWithdrawnAt()).isNull();
    }

    @Test
    void 주최자_권한을_부여하면_ORGANIZER로_변경되고_회수하면_BUYER로_복원된다() {
        Member member = createBuyer();

        member.grantOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.ORGANIZER);

        member.revokeOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.BUYER);
    }

    @Test
    void 이미_같은_역할인_회원에게_권한_부여와_회수를_다시_호출해도_멱등하게_유지된다() {
        Member member = createBuyer();

        member.revokeOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.BUYER);

        member.grantOrganizer();
        member.grantOrganizer();
        assertThat(member.getRole()).isEqualTo(Role.ORGANIZER);
    }

    @Test
    void ADMIN_회원의_권한을_변경하려_하면_도메인_예외가_발생한다() {
        Member admin = createAdmin();

        assertThatThrownBy(admin::grantOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED);

        assertThatThrownBy(admin::revokeOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED);
    }

    @Test
    void 회원을_탈퇴_처리하면_상태가_WITHDRAWN으로_변경되고_탈퇴_시각이_기록된다() {
        Member member = createBuyer();
        Instant withdrawnAt = Instant.parse("2026-12-04T06:00:00Z");

        member.withdraw(withdrawnAt);

        assertThat(member.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(member.getWithdrawnAt()).isEqualTo(withdrawnAt);
    }

    @Test
    void 이미_탈퇴한_회원을_다시_탈퇴_처리하면_도메인_예외가_발생한다() {
        Member member = createBuyer();
        Instant withdrawnAt = Instant.parse("2026-12-04T06:00:00Z");
        member.withdraw(withdrawnAt);

        assertThatThrownBy(() -> member.withdraw(Instant.parse("2026-12-04T07:00:00Z")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_MEMBER_ALREADY_WITHDRAWN);
    }

    @Test
    void ADMIN_회원을_탈퇴_처리하면_도메인_예외가_발생한다() {
        Member admin = createAdmin();

        assertThatThrownBy(() -> admin.withdraw(Instant.parse("2026-12-04T06:00:00Z")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED);
    }

    @Test
    void 탈퇴한_회원의_권한을_변경하려_하면_도메인_예외가_발생한다() {
        Member member = createBuyer();
        member.withdraw(Instant.parse("2026-12-04T06:00:00Z"));

        assertThatThrownBy(member::grantOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);

        assertThatThrownBy(member::revokeOrganizer)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(AuthErrorCode.AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);
    }

    private Member createBuyer() {
        return Member.create(SocialProvider.GOOGLE, "google-sub-123", "buyer@tiggle.io", "김티글");
    }

    private Member createAdmin() {
        return Member.createAdmin(SocialProvider.GOOGLE, "google-admin-1", "admin@tiggle.io", "관리자");
    }
}
