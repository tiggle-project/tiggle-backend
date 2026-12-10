package com.tiggle.core.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MemberRepositoryIntegrationTest {

    @Autowired
    private MemberRepository memberRepository;

    @AfterEach
    void tearDown() {
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("Flyway가 생성한 members 테이블에 회원을 저장하고 조회할 수 있다")
    void savesAndFindsActiveMember() {
        Member saved = memberRepository.saveAndFlush(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-sub-001")
                .email("buyer@tiggle.io")
                .name("김티글")
                .build());

        Member found = memberRepository
                .findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-sub-001")
                .orElseThrow();

        assertThat(saved.getId()).isNotNull();
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getEmail()).isEqualTo("buyer@tiggle.io");
        assertThat(found.getName()).isEqualTo("김티글");
        assertThat(found.getRole()).isEqualTo(Role.BUYER);
        assertThat(found.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
        assertThat(found.getWithdrawnAt()).isNull();
        assertThat(found.getVersion()).isEqualTo(0L);
    }

    @Test
    @DisplayName("동일한 소셜 계정으로 활성 회원을 중복 저장하면 DB 부분 유니크 제약에 의해 실패한다")
    void duplicateActiveSocialAccountThrowsDataIntegrityViolation() {
        memberRepository.saveAndFlush(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-dup-001")
                .email("dup@tiggle.io")
                .name("김티글")
                .build());

        Member duplicated = Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-dup-001")
                .email("dup2@tiggle.io")
                .name("김중복")
                .build();

        assertThatThrownBy(() -> memberRepository.saveAndFlush(duplicated))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("기존 회원이 탈퇴 상태이면 동일한 소셜 계정으로 새 활성 회원 저장이 허용된다")
    void allowsRejoiningAfterWithdrawalWithSameSocialAccount() {
        Member original = memberRepository.saveAndFlush(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-rejoin-001")
                .email("rejoin@tiggle.io")
                .name("기존회원")
                .build());
        original.withdraw(Instant.parse("2026-12-04T06:00:00Z"));
        memberRepository.saveAndFlush(original);

        Member rejoined = memberRepository.saveAndFlush(Member.builder()
                .provider(SocialProvider.GOOGLE)
                .providerId("google-rejoin-001")
                .email("rejoin@tiggle.io")
                .name("재가입회원")
                .build());

        Member activeMember = memberRepository
                .findActiveByProviderAndProviderId(SocialProvider.GOOGLE, "google-rejoin-001")
                .orElseThrow();

        assertThat(rejoined.getId()).isNotEqualTo(original.getId());
        assertThat(activeMember.getId()).isEqualTo(rejoined.getId());
        assertThat(activeMember.getName()).isEqualTo("재가입회원");
        assertThat(activeMember.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(memberRepository.count()).isEqualTo(2L);
    }
}
