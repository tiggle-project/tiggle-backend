package com.tiggle.core.auth.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    /** 회원 탈퇴와 타 도메인의 쓰기 트랜잭션을 같은 회원 행에서 직렬화하기 위해 비관적 쓰기 락으로 조회합니다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m WHERE m.id = :id")
    Optional<Member> findByIdForUpdate(@Param("id") Long id);

    Optional<Member> findByProviderAndProviderIdAndStatus(
            SocialProvider provider, String providerId, MemberStatus status);

    default Optional<Member> findActiveByProviderAndProviderId(SocialProvider provider, String providerId) {
        return findByProviderAndProviderIdAndStatus(provider, providerId, MemberStatus.ACTIVE);
    }
}
