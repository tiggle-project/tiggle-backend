package com.tiggle.core.auth.domain;

import com.tiggle.core.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "members")
public class Member extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private SocialProvider provider;

    @Column(name = "provider_id", nullable = false)
    private String providerId;

    @Column(name = "email", nullable = false)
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

    protected Member() {}

    private Member(SocialProvider provider, String providerId, String email, String name) {
        this.provider = provider;
        this.providerId = providerId;
        this.email = email;
        this.name = name;
        this.role = Role.BUYER;
        this.status = MemberStatus.ACTIVE;
    }

    // 1. 소셜 로그인으로 처음 온 사용자는 구매자(BUYER)로 가입
    public static Member registerBuyer(SocialProvider provider, String providerId, String email, String name) {
        return new Member(provider, providerId, email, name);
    }

    // 2. 관리자가 권한을 바꿀 때 사용. 바뀐 권한은 다음 요청의 인증 필터가 DB에서 다시 읽음
    public void changeRole(Role newRole) {
        this.role = newRole;
    }

    // 3. 탈퇴는 행을 지우지 않고 상태만 바꿈(탈퇴 조건 정책: siyeong/docs/decisions.md)
    public void withdraw(Instant now) {
        this.status = MemberStatus.WITHDRAWN;
        this.withdrawnAt = now;
    }

    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    public Long getId() {
        return id;
    }

    public SocialProvider getProvider() {
        return provider;
    }

    public String getProviderId() {
        return providerId;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public Role getRole() {
        return role;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public Instant getWithdrawnAt() {
        return withdrawnAt;
    }
}
