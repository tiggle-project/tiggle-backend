package com.tiggle.core.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.tiggle.core.TestcontainersConfiguration;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TransactionIsolationIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("HikariCP의 데이터소스와 JDBC 커넥션에 READ COMMITTED 격리 수준이 적용된다")
    void hikariDataSourceConfiguresReadCommittedIsolation() throws SQLException {
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        HikariDataSource hikariDataSource = (HikariDataSource) dataSource;
        assertThat(hikariDataSource.getTransactionIsolation()).isEqualTo("TRANSACTION_READ_COMMITTED");

        try (Connection connection = dataSource.getConnection()) {
            assertThat(connection.getTransactionIsolation()).isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        }
    }

    @Test
    @DisplayName("PostgreSQL의 트랜잭션 안에서 SHOW transaction_isolation을 조회하면 read committed가 반환된다")
    void transactionSessionUsesReadCommittedIsolation() {
        String isolationLevel = transactionTemplate.execute(
                status -> jdbcTemplate.queryForObject("SHOW transaction_isolation", String.class));

        assertThat(isolationLevel).isEqualTo("read committed");
    }
}
