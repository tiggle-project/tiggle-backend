package com.tiggle.core.auth.application;

import com.tiggle.core.auth.api.MemberWithdrawalGuard;
import com.tiggle.core.auth.domain.AssignableRole;
import com.tiggle.core.auth.domain.AuthErrorCode;
import com.tiggle.core.auth.domain.AuthenticatedMember;
import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.common.error.BusinessException;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 회원 정보 조회, 소셜 로그인 가입, 관리자 권한 변경 및 회원 탈퇴 유스케이스를 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
public class MemberService {

    private final MemberRepository memberRepository;
    private final AuthTokenService authTokenService;
    private final List<MemberWithdrawalGuard> memberWithdrawalGuards;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate requiresNewTransactionTemplate;

    public MemberService(
            MemberRepository memberRepository,
            PlatformTransactionManager transactionManager,
            AuthTokenService authTokenService,
            List<MemberWithdrawalGuard> memberWithdrawalGuards,
            Clock clock) {
        this.memberRepository = memberRepository;
        this.authTokenService = authTokenService;
        this.memberWithdrawalGuards =
                List.copyOf(Objects.requireNonNull(memberWithdrawalGuards, "memberWithdrawalGuards must not be null"));
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTransactionTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTransactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public MemberInfo getMyInfo(Long memberId) {
        return memberRepository
                .findById(memberId)
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE)
                .map(MemberInfo::from)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));
    }

    public MemberInfo findOrRegisterSocialMember(SocialMemberProfile profile) {
        Objects.requireNonNull(profile, "profile must not be null");
        Member member = memberRepository
                .findActiveByProviderAndProviderId(profile.provider(), profile.providerId())
                .orElseGet(() -> registerSocialMember(profile));
        return MemberInfo.from(member);
    }

    @Transactional
    public MemberRoleResult updateMemberRole(Long memberId, AssignableRole targetRole) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Objects.requireNonNull(targetRole, "targetRole must not be null");

        Member member = memberRepository
                .findById(memberId)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));

        switch (targetRole) {
            case ORGANIZER -> member.grantOrganizer();
            case BUYER -> member.revokeOrganizer();
            default -> throw new IllegalStateException("지원하지 않는 권한 값입니다: " + targetRole);
        }

        log.info("회원 권한을 변경했습니다. memberId={}, role={}", memberId, member.getRole());
        return MemberRoleResult.from(member);
    }

    public void withdrawMe(AuthenticatedMember authenticatedMember) {
        Objects.requireNonNull(authenticatedMember, "authenticatedMember must not be null");
        Long memberId = authenticatedMember.memberId();

        transactionTemplate.executeWithoutResult(status -> {
            Member member = memberRepository
                    .findByIdForUpdate(memberId)
                    .orElseThrow(() -> new BusinessException(AuthErrorCode.MEMBER_NOT_FOUND));
            member.validateWithdrawable();
            for (MemberWithdrawalGuard guard : memberWithdrawalGuards) {
                guard.validateWithdrawable(memberId);
            }
            member.withdraw(clock.instant());
        });

        log.info("회원 논리 삭제를 완료했습니다. memberId={}", memberId);

        try {
            authTokenService.revokeAllTokens(authenticatedMember);
        } catch (RuntimeException exception) {
            log.warn(
                    "회원 탈퇴 후 토큰 무효화에 실패했습니다. DB 탈퇴 상태로 후속 요청은 차단됩니다. memberId={}, reason={}",
                    memberId,
                    exception.getMessage());
        }
    }

    private Member registerSocialMember(SocialMemberProfile profile) {
        try {
            Member savedMember = requiresNewTransactionTemplate.execute(status -> {
                Member newMember = Member.builder()
                        .provider(profile.provider())
                        .providerId(profile.providerId())
                        .email(profile.email())
                        .name(profile.name())
                        .build();
                return memberRepository.saveAndFlush(newMember);
            });
            return Objects.requireNonNull(savedMember, "저장된 회원 객체는 null일 수 없습니다.");
        } catch (DataIntegrityViolationException exception) {
            log.warn(
                    "동시에 들어온 소셜 최초 가입 요청이 충돌하여 기존 활성 회원을 다시 조회합니다. provider={}, providerId={}",
                    profile.provider(),
                    profile.providerId());
            return memberRepository
                    .findActiveByProviderAndProviderId(profile.provider(), profile.providerId())
                    .orElseThrow(() -> exception);
        }
    }
}
