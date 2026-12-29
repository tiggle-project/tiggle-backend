package com.tiggle.core.auth.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "members")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 30)
    private SocialProvider provider;

    @Column(name = "provider_id", nullable = false, length = 255)
    private String providerId;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MemberStatus status;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder
    private Member(SocialProvider provider, String providerId, String email, String name) {
        this(provider, providerId, email, name, Role.BUYER, MemberStatus.ACTIVE);
    }

    private Member(
            SocialProvider provider, String providerId, String email, String name, Role role, MemberStatus status) {
        this.provider = Objects.requireNonNull(provider, "provider must not be null");
        this.providerId = Objects.requireNonNull(providerId, "providerId must not be null");
        this.email = Objects.requireNonNull(email, "email must not be null");
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    @Builder(builderMethodName = "adminBuilder", builderClassName = "AdminMemberBuilder")
    public static Member createAdmin(SocialProvider provider, String providerId, String email, String name) {
        return new Member(provider, providerId, email, name, Role.ADMIN, MemberStatus.ACTIVE);
    }

    public void grantOrganizer() {
        validateRoleChangeAllowed();
        this.role = Role.ORGANIZER;
    }

    public void revokeOrganizer() {
        validateRoleChangeAllowed();
        this.role = Role.BUYER;
    }

    /** 탈퇴한 회원의 후속 쓰기 작업을 막기 위해 활성 상태 여부를 검증합니다. */
    public void validateActive() {
        if (this.status == MemberStatus.WITHDRAWN) {
            throw new BusinessException(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);
        }
    }

    /** 외부 탈퇴 가드 실행 전에 계정 자체의 탈퇴 가능 여부를 먼저 검증해 불필요한 타 도메인 조회와 상태 오염을 막습니다. */
    public void validateWithdrawable() {
        if (this.role == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.ADMIN_WITHDRAWAL_NOT_ALLOWED);
        }
        if (this.status == MemberStatus.WITHDRAWN) {
            throw new BusinessException(AuthErrorCode.MEMBER_ALREADY_WITHDRAWN);
        }
    }

    public void withdraw(Instant withdrawnAt) {
        Objects.requireNonNull(withdrawnAt, "withdrawnAt must not be null");
        validateWithdrawable();
        this.status = MemberStatus.WITHDRAWN;
        this.withdrawnAt = withdrawnAt;
    }

    private void validateRoleChangeAllowed() {
        if (this.role == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.ADMIN_ROLE_CHANGE_NOT_ALLOWED);
        }
        if (this.status == MemberStatus.WITHDRAWN) {
            throw new BusinessException(AuthErrorCode.WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);
        }
    }
}
