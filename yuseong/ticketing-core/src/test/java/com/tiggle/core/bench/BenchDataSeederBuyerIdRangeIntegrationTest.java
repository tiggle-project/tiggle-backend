package com.tiggle.core.bench;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

import com.tiggle.core.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles({"test", "bench-seed"})
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
            "tiggle.bench.seed.auto-run=false",
            "tiggle.bench.seed.buyer-count=4",
            "tiggle.bench.seed.total-seats=4",
            "tiggle.bench.seed.hot-available-seats=2"
        })
class BenchDataSeederBuyerIdRangeIntegrationTest {

    @Autowired
    private BenchDataSeeder benchDataSeeder;

    @MockitoSpyBean
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private Clock clock;

    @Test
    @DisplayName("구매자 배치 삽입 사이에 일반 회원이 가입해도 시더가 반환하는 구매자 ID 범위는 연속성을 유지한다")
    void maintainsContiguousBuyerIdRangeWhenNonBenchMemberIsInsertedBetweenBatches() {
        TransactionTemplate requiresNewTx = new TransactionTemplate(transactionManager);
        requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        AtomicBoolean injected = new AtomicBoolean(false);
        AtomicLong injectedMemberId = new AtomicLong(-1L);

        doAnswer(invocation -> {
                    int[] result = (int[]) invocation.callRealMethod();
                    String sql = invocation.getArgument(0, String.class);
                    // 구매자 청크 삽입 사이에 별도 트랜잭션이 시퀀스 번호를 소비하는 동시 가입 상황을 재현합니다.
                    if (sql != null && sql.contains("INSERT INTO members") && injected.compareAndSet(false, true)) {
                        Timestamp now = Timestamp.from(clock.instant());
                        Long id =
                                requiresNewTx.execute(status -> jdbcTemplate.queryForObject("""
                                INSERT INTO members (
                                    provider, provider_id, email, name, role, status, version, created_at, updated_at
                                )
                                VALUES ('GOOGLE', 'normal-gap-user', 'gap@tiggle.test', '중간 가입 회원', 'BUYER', 'ACTIVE', 0, ?, ?)
                                RETURNING id
                                """, Long.class, now, now));
                        if (id != null) {
                            injectedMemberId.set(id);
                        }
                    }
                    return result;
                })
                .when(jdbcTemplate)
                .batchUpdate(anyString(), any(BatchPreparedStatementSetter.class));

        try {
            BenchSeedProperties properties = BenchSeedProperties.builder()
                    .autoRun(false)
                    .distribution(BenchDistribution.SPREAD)
                    .buyerCount(4)
                    .totalSeats(4)
                    .hotAvailableSeats(2)
                    .batchSize(2)
                    .build();

            BenchSeedResult result = benchDataSeeder.seed(properties);

            assertThat(injected.get())
                    .as("테스트 전제로 구매자 배치 삽입 사이에 일반 회원이 삽입되어야 합니다.")
                    .isTrue();
            assertThat(result.lastBuyerId() - result.firstBuyerId() + 1)
                    .as("구매자 ID 범위가 연속되어 lastBuyerId - firstBuyerId + 1 == buyerCount여야 합니다.")
                    .isEqualTo(4L);

            Integer nonBenchInRangeCount =
                    jdbcTemplate.queryForObject("""
                    SELECT COUNT(*)
                    FROM members
                    WHERE id BETWEEN ? AND ?
                      AND provider_id NOT LIKE 'bench-buyer-%'
                    """, Integer.class, result.firstBuyerId(), result.lastBuyerId());
            assertThat(nonBenchInRangeCount)
                    .as("반환된 구매자 ID 범위 안에는 비벤치마크 회원이 섞여 있으면 안 됩니다.")
                    .isZero();
        } finally {
            if (injectedMemberId.get() > 0) {
                requiresNewTx.executeWithoutResult(
                        status -> jdbcTemplate.update("DELETE FROM members WHERE id = ?", injectedMemberId.get()));
            }
        }
    }

    @Test
    @DisplayName("사전 할당된 구매자 ID 목록에 빈 번호가 생기면 삽입 전에 예외로 시딩을 중단하고 롤백한다")
    void abortsWhenPreAllocatedBuyerIdsAreNotContiguous() {
        doReturn(List.of(1000L, 1001L, 1003L, 1004L))
                .when(jdbcTemplate)
                .queryForList(
                        eq("SELECT nextval(pg_get_serial_sequence('members', 'id')) FROM generate_series(1, ?)"),
                        eq(Long.class),
                        eq(4));

        BenchSeedProperties properties = BenchSeedProperties.builder()
                .autoRun(false)
                .distribution(BenchDistribution.SPREAD)
                .buyerCount(4)
                .totalSeats(4)
                .hotAvailableSeats(2)
                .batchSize(2)
                .build();

        assertThatThrownBy(() -> benchDataSeeder.seed(properties))
                .as("사전 할당된 구매자 ID가 연속되지 않으면 즉시 IllegalStateException으로 중단되어야 합니다.")
                .isInstanceOf(IllegalStateException.class);

        Integer insertedBuyerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE id IN (1000, 1001, 1003, 1004)", Integer.class);
        assertThat(insertedBuyerCount)
                .as("연속성 검증 실패 시 불연속 ID의 구매자 행이 DB에 삽입되면 안 됩니다.")
                .isZero();
    }
}
