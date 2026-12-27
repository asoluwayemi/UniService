package com.uniservice.analytics;

import com.uniservice.analytics.repository.WorkforceQueries;
import com.uniservice.analytics.repository.WorkforceQueries.Scope;
import com.uniservice.staff.entity.StaffCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Runs every analytics query against the throwaway PostgreSQL that CI provides (see MigrationsApplyTest), with and
 * without filters, so a typo in the SQL fails the build. Skipped unless MIGRATION_TEST_DB_URL is set.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "MIGRATION_TEST_DB_URL", matches = ".+")
class WorkforceQueriesPostgresTest {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("MIGRATION_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("MIGRATION_TEST_DB_USER", "postgres"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("MIGRATION_TEST_DB_PASSWORD", ""));
    }

    @Autowired private WorkforceQueries queries;

    @Test
    void everyQueryRuns() {
        LocalDate today = LocalDate.of(2027, 6, 15);
        for (Scope s : new Scope[]{Scope.all(), new Scope(Set.of(1L, 2L), StaffCategory.ACADEMIC), new Scope(Set.of(), null)}) {
            assertThatCode(() -> {
                queries.units();
                queries.hiresByMonth(s);
                queries.exitsByMonth(s);
                queries.currentMix(s, today);
                queries.currentByGrade(s);
                queries.currentAcademicByDesignation(s);
                queries.currentByQualification(s);
                queries.retirementCandidates(s, today.minusYears(60), today.minusYears(30));
                queries.posts(s);
                queries.holders(s);
                queries.leaveByType(s, today.minusYears(1), today);
                queries.payrollByPeriodAndUnit(s, "2026-01", "2027-06");
                queries.overtimeByPeriodAndUnit(s, "2026-01", "2027-06");
            }).doesNotThrowAnyException();
        }
    }
}
