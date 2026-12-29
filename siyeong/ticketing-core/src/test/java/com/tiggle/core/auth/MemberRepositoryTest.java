package com.tiggle.core.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.auth.domain.Member;
import com.tiggle.core.auth.domain.MemberRepository;
import com.tiggle.core.auth.domain.MemberStatus;
import com.tiggle.core.auth.domain.Role;
import com.tiggle.core.auth.domain.SocialProvider;
import com.tiggle.core.support.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// M1-1 작업 1: Flyway가 만든 회원 테이블에 저장·조회가 되는지 실제 PostgreSQL로 확인
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MemberRepositoryTest {

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Flyway가 V1, V2 마이그레이션을 적용한다")
    void flywayAppliesMigrations() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank", String.class);

        assertThat(versions).containsExactly("1", "2");
    }

    @Test
    @DisplayName("회원을 저장하고 제공자와 제공자 ID로 다시 찾으면 같은 정보가 나온다")
    void saveAndFindByProviderAccount() {
        memberRepository.saveAndFlush(
                Member.registerBuyer(SocialProvider.GOOGLE, "google-sub-1", "buyer@example.com", "구매자"));

        Member found = memberRepository
                .findByProviderAndProviderId(SocialProvider.GOOGLE, "google-sub-1")
                .orElseThrow();

        assertThat(found.getEmail()).isEqualTo("buyer@example.com");
        assertThat(found.getName()).isEqualTo("구매자");
        assertThat(found.getRole()).isEqualTo(Role.BUYER);
        assertThat(found.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("같은 소셜 계정으로 두 번 저장하면 유일 제약에 막힌다")
    void duplicateProviderAccountIsRejected() {
        memberRepository.saveAndFlush(
                Member.registerBuyer(SocialProvider.GOOGLE, "google-sub-dup", "a@example.com", "회원A"));

        assertThatThrownBy(() -> memberRepository.saveAndFlush(
                        Member.registerBuyer(SocialProvider.GOOGLE, "google-sub-dup", "b@example.com", "회원B")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
