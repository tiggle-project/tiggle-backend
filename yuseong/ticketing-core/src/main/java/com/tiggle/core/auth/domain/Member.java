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
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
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

    private Member(
            SocialProvider provider, String providerId, String email, String name, Role role, MemberStatus status) {
        this.provider = provider;
        this.providerId = providerId;
        this.email = email;
        this.name = name;
        this.role = role;
        this.status = status;
    }

    public static Member create(SocialProvider provider, String providerId, String email, String name) {
        return new Member(provider, providerId, email, name, Role.BUYER, MemberStatus.ACTIVE);
    }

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

    public void withdraw(Instant withdrawnAt) {
        Objects.requireNonNull(withdrawnAt, "withdrawnAt must not be null");
        if (this.role == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.AUTH_ADMIN_WITHDRAWAL_NOT_ALLOWED);
        }
        if (this.status == MemberStatus.WITHDRAWN) {
            throw new BusinessException(AuthErrorCode.AUTH_MEMBER_ALREADY_WITHDRAWN);
        }
        this.status = MemberStatus.WITHDRAWN;
        this.withdrawnAt = withdrawnAt;
    }

    private void validateRoleChangeAllowed() {
        if (this.role == Role.ADMIN) {
            throw new BusinessException(AuthErrorCode.AUTH_ADMIN_ROLE_CHANGE_NOT_ALLOWED);
        }
        if (this.status == MemberStatus.WITHDRAWN) {
            throw new BusinessException(AuthErrorCode.AUTH_WITHDRAWN_MEMBER_ROLE_CHANGE_NOT_ALLOWED);
        }
    }
}
