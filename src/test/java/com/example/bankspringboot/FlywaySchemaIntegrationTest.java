package com.example.bankspringboot;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class FlywaySchemaIntegrationTest extends BaseIntegrationTest {
  @Autowired JdbcTemplate jdbc;
  @Autowired Flyway flyway;

  @Test
  void freshSchemaMigratesBeforeJpaAndIsRepeatable() {
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables "
        + "WHERE table_schema = DATABASE() AND table_name IN "
        + "('users','admin','customers','customer_type','accounts',"
        + "'account_status_history','transactions','scheduled_transaction',"
        + "'scheduled_tx_execution','idempotency_key','invalidated_token','alert',"
        + "'role','permission','role_permissions','user_role')",
        Integer.class)).isEqualTo(16);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.referential_constraints "
        + "WHERE constraint_schema = DATABASE()", Integer.class)).isEqualTo(14);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.statistics "
        + "WHERE table_schema = DATABASE() AND table_name = 'transactions' "
        + "AND index_name IN ('idx_transaction_created_at','idx_account_id_created_at') "
        + "AND seq_in_index = 1", Integer.class)).isEqualTo(2);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1",
        Integer.class)).isEqualTo(2);
    assertThat(flyway.migrate().migrationsExecuted).isZero();
  }

  @Test
  void referenceDataSupportsCustomerCreation() {
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM permission", Integer.class)).isEqualTo(6);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM role", Integer.class)).isEqualTo(2);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class)).isEqualTo(8);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM customer_type", Integer.class)).isEqualTo(2);
  }
}
