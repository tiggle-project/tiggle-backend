package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.common.error.BusinessException;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 회원 정보 조회와 소셜 로그인 가입 유스케이스를 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final TransactionTemplate requiresNewTransactionTemplate;

    public MemberService(MemberRepository memberRepository, PlatformTransactionManager transactionManager) {
        this.memberRepository = memberRepository;
        this.requiresNewTransactionTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTransactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public Member getMyInfo(Long memberId) {
        return memberRepository
                .findById(memberId)
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));
    }

    public Member findOrRegisterSocialMember(SocialProvider provider, String providerId, String email, String name) {
        return memberRepository
                .findActiveByProviderAndProviderId(provider, providerId)
                .orElseGet(() -> registerSocialMember(provider, providerId, email, name));
    }

    private Member registerSocialMember(SocialProvider provider, String providerId, String email, String name) {
        try {
            Member savedMember = requiresNewTransactionTemplate.execute(status -> {
                Member newMember = Member.builder()
                        .provider(provider)
                        .providerId(providerId)
                        .email(email)
                        .name(name)
                        .build();
                return memberRepository.saveAndFlush(newMember);
            });
            return Objects.requireNonNull(savedMember, "저장된 회원 객체는 null일 수 없습니다.");
        } catch (DataIntegrityViolationException exception) {
            log.warn("동시에 들어온 소셜 최초 가입 요청이 충돌하여 기존 활성 회원을 다시 조회합니다. provider={}, providerId={}", provider, providerId);
            return memberRepository
                    .findActiveByProviderAndProviderId(provider, providerId)
                    .orElseThrow(() -> exception);
        }
    }
}
