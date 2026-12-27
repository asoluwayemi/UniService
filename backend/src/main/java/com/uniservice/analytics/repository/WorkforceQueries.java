package com.uniservice.analytics.repository;

import com.uniservice.staff.entity.StaffCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Grouped read-only queries behind the workforce analytics dashboard. Every query counts or sums in PostgreSQL and
 * returns one row per group, never one row per staff member (the retirement query is the one exception: it returns
 * only the few people within five years of their retirement date, so the retirement rule can be applied to them).
 */
@Repository
@RequiredArgsConstructor
public class WorkforceQueries {

    /** Which staff a query covers: the units (null = every unit, and staff with no unit) and the category (null = all). */
    public record Scope(Set<Long> unitIds, StaffCategory category) {
        public static Scope all() { return new Scope(null, null); }
    }

    public record UnitRow(Long id, String name, Long parentId, boolean active) {}
    public record MonthCount(int year, int month, long count) {}
    public record ExitCount(int year, int month, String type, long count) {}
    /** Current staff counted by unit, category, gender and age band. */
    public record MixCount(Long unitId, String category, String gender, String ageBand, long count) {}
    public record KeyCount(String key, long count) {}
    public record RetirementCandidate(Long id, Long unitId, String category, String employmentType, String designation,
                                      String cadre, LocalDate dateOfBirth, LocalDate dateOfFirstAppointment, LocalDate dateOfHire) {}
    public record PostCount(Long unitId, String category, String designation, int approved) {}
    public record HolderCount(Long unitId, String designation, long count) {}
    public record LeaveCount(String type, long days, long requests) {}
    public record CostCount(String period, Long unitId, BigDecimal amount, BigDecimal secondAmount, long count) {}

    public static final String AGE_UNDER_30 = "Under 30";
    public static final String AGE_30S = "30-39";
    public static final String AGE_40S = "40-49";
    public static final String AGE_50S = "50-59";
    public static final String AGE_60_PLUS = "60 and over";
    public static final String NOT_RECORDED = "Not recorded";
    public static final List<String> AGE_BANDS = List.of(AGE_UNDER_30, AGE_30S, AGE_40S, AGE_50S, AGE_60_PLUS, NOT_RECORDED);

    /** Qualification levels, highest first; 0 means none recorded. */
    public static final List<String> QUALIFICATION_LEVELS = List.of(
            NOT_RECORDED, "Other", "Diploma / certificate", "First degree / HND", "Masters", "Doctorate");

    /** Staff still serving, or gone with a completed separation (so their exit date is known). */
    private static final String COUNTED = "(p.employment_status <> 'SEPARATED' OR EXISTS (SELECT 1 FROM separation_requests s0 "
            + "WHERE s0.staff_profile_id = p.id AND s0.status = 'COMPLETED'))";

    private static final String CURRENT = "p.employment_status <> 'SEPARATED'";

    private static final String QUALIFICATION_LEVEL = "MAX(CASE "
            + "WHEN q.degree ~* '(ph\\.?\\s*d|doctor|d\\.?\\s*phil|\\md\\.?\\s*sc\\M)' THEN 5 "
            + "WHEN q.degree ~* '(master|\\mm\\.?\\s*(sc|a|ed|phil|eng|tech|ba|pa|pharm|ph)\\M|\\mllm\\M)' THEN 4 "
            + "WHEN q.degree ~* '(bachelor|\\mb\\.?\\s*(sc|a|ed|eng|tech|pharm|agric)\\M|\\mllb\\M|\\mmbbs\\M|\\mhnd\\M)' THEN 3 "
            + "WHEN q.degree ~* '(diploma|certificate|\\mnd\\M|\\mnce\\M|\\mssce\\M|\\mwaec\\M|\\mond\\M)' THEN 2 "
            + "ELSE 1 END)";

    private final NamedParameterJdbcTemplate jdbc;

    public List<UnitRow> units() {
        return jdbc.query("SELECT id, name, parent_id, status FROM org_units ORDER BY name", new MapSqlParameterSource(),
                (rs, i) -> new UnitRow(rs.getLong("id"), rs.getString("name"), longOrNull(rs, "parent_id"), "ACTIVE".equals(rs.getString("status"))));
    }

    /** Hires by month, all time, of everyone whose employment period is known. */
    public List<MonthCount> hiresByMonth(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT CAST(EXTRACT(YEAR FROM p.date_of_hire) AS INT) y, CAST(EXTRACT(MONTH FROM p.date_of_hire) AS INT) m, COUNT(*) c "
                + "FROM staff_profiles p WHERE " + COUNTED + staff(scope, params, true) + " GROUP BY 1, 2";
        return jdbc.query(sql, params, (rs, i) -> new MonthCount(rs.getInt("y"), rs.getInt("m"), rs.getLong("c")));
    }

    /** Exits by month and separation type, all time: the latest completed separation of each person who has left. */
    public List<ExitCount> exitsByMonth(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT CAST(EXTRACT(YEAR FROM x.last_working_day) AS INT) y, CAST(EXTRACT(MONTH FROM x.last_working_day) AS INT) m, "
                + "x.separation_type t, COUNT(*) c FROM ("
                + "SELECT DISTINCT ON (s.staff_profile_id) s.staff_profile_id, s.last_working_day, s.separation_type "
                + "FROM separation_requests s JOIN staff_profiles p ON p.id = s.staff_profile_id "
                + "WHERE s.status = 'COMPLETED' AND p.employment_status = 'SEPARATED'" + staff(scope, params, true)
                + " ORDER BY s.staff_profile_id, s.last_working_day DESC) x GROUP BY 1, 2, 3";
        return jdbc.query(sql, params, (rs, i) -> new ExitCount(rs.getInt("y"), rs.getInt("m"), rs.getString("t"), rs.getLong("c")));
    }

    /** Current staff by unit, category, gender and age band (age on {@code today}). */
    public List<MixCount> currentMix(Scope scope, LocalDate today) {
        MapSqlParameterSource params = new MapSqlParameterSource("today", Date.valueOf(today));
        String age = "CASE WHEN p.date_of_birth IS NULL THEN '" + NOT_RECORDED + "' "
                + "WHEN p.date_of_birth > CAST(:today AS DATE) - INTERVAL '30 years' THEN '" + AGE_UNDER_30 + "' "
                + "WHEN p.date_of_birth > CAST(:today AS DATE) - INTERVAL '40 years' THEN '" + AGE_30S + "' "
                + "WHEN p.date_of_birth > CAST(:today AS DATE) - INTERVAL '50 years' THEN '" + AGE_40S + "' "
                + "WHEN p.date_of_birth > CAST(:today AS DATE) - INTERVAL '60 years' THEN '" + AGE_50S + "' "
                + "ELSE '" + AGE_60_PLUS + "' END";
        String sql = "SELECT p.org_unit_id u, p.category cat, p.gender g, " + age + " band, COUNT(*) c "
                + "FROM staff_profiles p WHERE " + CURRENT + staff(scope, params, true) + " GROUP BY 1, 2, 3, 4";
        return jdbc.query(sql, params, (rs, i) -> new MixCount(longOrNull(rs, "u"), rs.getString("cat"), rs.getString("g"),
                rs.getString("band"), rs.getLong("c")));
    }

    /** Current staff by grade level (key null when not recorded). */
    public List<KeyCount> currentByGrade(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT CAST(p.grade_level AS VARCHAR) k, COUNT(*) c FROM staff_profiles p WHERE " + CURRENT
                + staff(scope, params, true) + " GROUP BY p.grade_level";
        return jdbc.query(sql, params, (rs, i) -> new KeyCount(rs.getString("k"), rs.getLong("c")));
    }

    /** Current academic staff by designation, for the academic-rank breakdown. */
    public List<KeyCount> currentAcademicByDesignation(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT p.designation k, COUNT(*) c FROM staff_profiles p WHERE " + CURRENT + " AND p.category = 'ACADEMIC'"
                + staff(scope, params, false) + " GROUP BY p.designation";
        return jdbc.query(sql, params, (rs, i) -> new KeyCount(rs.getString("k"), rs.getLong("c")));
    }

    /** Current staff by highest recorded qualification level (key "0" to "5", see {@link #QUALIFICATION_LEVELS}). */
    public List<KeyCount> currentByQualification(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT CAST(COALESCE(ql.lvl, 0) AS VARCHAR) k, COUNT(*) c FROM staff_profiles p "
                + "LEFT JOIN (SELECT q.staff_profile_id, " + QUALIFICATION_LEVEL + " lvl FROM academic_qualifications q "
                + "GROUP BY q.staff_profile_id) ql ON ql.staff_profile_id = p.id WHERE " + CURRENT
                + staff(scope, params, true) + " GROUP BY 1";
        return jdbc.query(sql, params, (rs, i) -> new KeyCount(rs.getString("k"), rs.getLong("c")));
    }

    /** Pensionable current staff old enough, or long enough in service, that they may retire before the cut-off dates. */
    public List<RetirementCandidate> retirementCandidates(Scope scope, LocalDate bornOnOrBefore, LocalDate serviceFromOnOrBefore) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("dob", Date.valueOf(bornOnOrBefore)).addValue("svc", Date.valueOf(serviceFromOnOrBefore));
        String sql = "SELECT p.id, p.org_unit_id, p.category, p.employment_type, p.designation, p.cadre, p.date_of_birth, "
                + "p.date_of_first_appointment, p.date_of_hire FROM staff_profiles p WHERE " + CURRENT
                + " AND p.employment_type NOT IN ('CONTRACT', 'ADJUNCT')"
                + " AND (p.date_of_birth <= :dob OR COALESCE(p.date_of_first_appointment, p.date_of_hire) <= :svc)"
                + staff(scope, params, true);
        return jdbc.query(sql, params, (rs, i) -> new RetirementCandidate(rs.getLong("id"), longOrNull(rs, "org_unit_id"),
                rs.getString("category"), rs.getString("employment_type"), rs.getString("designation"), rs.getString("cadre"),
                date(rs, "date_of_birth"), date(rs, "date_of_first_appointment"), date(rs, "date_of_hire")));
    }

    /** Approved establishment posts in scope. */
    public List<PostCount> posts(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder sql = new StringBuilder("SELECT e.org_unit_id, e.category, e.designation, e.approved_count FROM establishment_posts e WHERE 1 = 1");
        if (scope.unitIds() != null) {
            sql.append(" AND e.org_unit_id IN (:unitIds)");
            params.addValue("unitIds", nonEmpty(scope.unitIds()));
        }
        if (scope.category() != null) {
            sql.append(" AND e.category = :category");
            params.addValue("category", scope.category().name());
        }
        return jdbc.query(sql.toString(), params, (rs, i) -> new PostCount(rs.getLong("org_unit_id"), rs.getString("category"),
                rs.getString("designation"), rs.getInt("approved_count")));
    }

    /** Current staff by unit and designation: who fills the establishment posts (any category, as the establishment counts them). */
    public List<HolderCount> holders(Scope scope) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT p.org_unit_id u, p.designation d, COUNT(*) c FROM staff_profiles p WHERE " + CURRENT
                + " AND p.org_unit_id IS NOT NULL AND p.designation IS NOT NULL" + staff(new Scope(scope.unitIds(), null), params, true)
                + " GROUP BY 1, 2";
        return jdbc.query(sql, params, (rs, i) -> new HolderCount(rs.getLong("u"), rs.getString("d"), rs.getLong("c")));
    }

    /** Approved leave starting in the range, by leave type: days counted and number of requests. */
    public List<LeaveCount> leaveByType(Scope scope, LocalDate from, LocalDate to) {
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to));
        String sql = "SELECT l.leave_type t, SUM(COALESCE(l.working_days, l.number_of_days)) d, COUNT(*) c FROM leave_requests l "
                + "JOIN staff_profiles p ON p.id = l.staff_profile_id WHERE l.status = 'APPROVED' AND l.start_date BETWEEN :from AND :to"
                + staff(scope, params, true) + " GROUP BY 1";
        return jdbc.query(sql, params, (rs, i) -> new LeaveCount(rs.getString("t"), rs.getLong("d"), rs.getLong("c")));
    }

    /** Finalised payroll by period and unit: gross pay, employer cost (gross + employer pension + benefits) and payslips. */
    public List<CostCount> payrollByPeriodAndUnit(Scope scope, String fromPeriod, String toPeriod) {
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("fromP", fromPeriod).addValue("toP", toPeriod);
        String sql = "SELECT r.period per, p.org_unit_id u, SUM(s.gross) a, SUM(s.gross + s.pension_employer + s.benefits_employer) b, COUNT(*) c "
                + "FROM payslips s JOIN payroll_runs r ON r.id = s.run_id JOIN staff_profiles p ON p.id = s.staff_profile_id "
                + "WHERE r.status = 'FINALIZED' AND r.period BETWEEN :fromP AND :toP" + staff(scope, params, true) + " GROUP BY 1, 2";
        return jdbc.query(sql, params, WorkforceQueries::cost);
    }

    /** Paid overtime by pay period and unit: amount, hours and claims. */
    public List<CostCount> overtimeByPeriodAndUnit(Scope scope, String fromPeriod, String toPeriod) {
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("fromP", fromPeriod).addValue("toP", toPeriod);
        String sql = "SELECT o.paid_period per, p.org_unit_id u, SUM(COALESCE(o.paid_amount, 0)) a, SUM(o.hours) b, COUNT(*) c "
                + "FROM overtime_claims o JOIN staff_profiles p ON p.id = o.staff_profile_id "
                + "WHERE o.status = 'PAID' AND o.paid_period BETWEEN :fromP AND :toP" + staff(scope, params, true) + " GROUP BY 1, 2";
        return jdbc.query(sql, params, WorkforceQueries::cost);
    }

    // ---- helpers ----

    /** The unit and category conditions on staff alias {@code p}; values are bound, never pasted into the SQL. */
    private static String staff(Scope scope, MapSqlParameterSource params, boolean withCategory) {
        StringBuilder out = new StringBuilder();
        if (scope.unitIds() != null) {
            out.append(" AND p.org_unit_id IN (:unitIds)");
            params.addValue("unitIds", nonEmpty(scope.unitIds()));
        }
        if (withCategory && scope.category() != null) {
            out.append(" AND p.category = :category");
            params.addValue("category", scope.category().name());
        }
        return out.toString();
    }

    /** An empty IN list is invalid SQL; -1 matches no unit. */
    private static Set<Long> nonEmpty(Set<Long> ids) {
        return ids.isEmpty() ? Set.of(-1L) : ids;
    }

    private static CostCount cost(ResultSet rs, int i) throws SQLException {
        return new CostCount(rs.getString("per"), longOrNull(rs, "u"), rs.getBigDecimal("a"), rs.getBigDecimal("b"), rs.getLong("c"));
    }

    private static Long longOrNull(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }

    private static LocalDate date(ResultSet rs, String col) throws SQLException {
        Date d = rs.getDate(col);
        return d == null ? null : d.toLocalDate();
    }
}
