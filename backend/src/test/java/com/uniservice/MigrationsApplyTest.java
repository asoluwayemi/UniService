package com.uniservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boots the full application against a real, empty PostgreSQL so that every Flyway migration is applied and
 * Hibernate (ddl-auto=validate) checks each entity against the resulting schema. Skipped unless
 * MIGRATION_TEST_DB_URL is set (CI sets it to a throwaway service container). Never point it at a database
 * with data you care about.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MIGRATION_TEST_DB_URL", matches = ".+")
class MigrationsApplyTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("MIGRATION_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("MIGRATION_TEST_DB_USER", "postgres"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("MIGRATION_TEST_DB_PASSWORD", ""));
    }

    @Autowired private JdbcTemplate jdbc;

    @Test
    void allMigrationsApplyAndEntitiesMatchSchema() {
        // Reaching this point means the context started: Flyway succeeded and schema validation passed.
        Integer applied = jdbc.queryForObject("select count(*) from flyway_schema_history where success = false", Integer.class);
        assertThat(applied).isZero();
    }

    @Test
    void newPermissionsAreSeededForTheirRoles() {
        Integer granted = jdbc.queryForObject(
                "select count(*) from role_permissions rp join permissions p on p.id = rp.permission_id "
                        + "where p.name in ('RECRUITMENT_MANAGE','PAYROLL_MANAGE','ATTENDANCE_MANAGE','AUDIT_READ','REPORT_READ','DOCUMENT_MANAGE','SEPARATION_MANAGE','TRAINING_MANAGE','DISCIPLINE_MANAGE','BENEFITS_MANAGE')",
                Integer.class);
        // HR_ADMIN+SYSTEM_ADMIN (recruitment, attendance, documents), FINANCE_OFFICER+SYSTEM_ADMIN (payroll),
        // AUDITOR+SYSTEM_ADMIN (audit), 4 roles (reports), HR_ADMIN+SYSTEM_ADMIN (separation, training, discipline),
        // HR_ADMIN+FINANCE_OFFICER+SYSTEM_ADMIN (benefits): 2+2+2+2+2+4+2+2+2+3 = 23
        assertThat(granted).isEqualTo(23);
    }
}
