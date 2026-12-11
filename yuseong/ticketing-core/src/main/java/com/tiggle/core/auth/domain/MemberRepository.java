package com.tiggle.core.auth.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByProviderAndProviderIdAndStatus(
            SocialProvider provider, String providerId, MemberStatus status);

    default Optional<Member> findActiveByProviderAndProviderId(SocialProvider provider, String providerId) {
        return findByProviderAndProviderIdAndStatus(provider, providerId, MemberStatus.ACTIVE);
    }
}
