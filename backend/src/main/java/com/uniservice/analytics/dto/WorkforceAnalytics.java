package com.uniservice.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The workforce analytics dashboard for one set of filters. Counts that could single people out are suppressed: a
 * {@link Slice} or {@link Cell} with {@code suppressed = true} has {@code count = null} and is shown as "&lt;5".
 * {@code pay} is null unless the viewer may see pay data; {@code teaching} is null when the teaching module has no
 * current semester or only non-academic staff were asked for.
 */
public record WorkforceAnalytics(
        Filters filters,
        Instant generatedAt,
        boolean payVisible,
        Summary summary,
        List<MonthPoint> headcount,
        List<YearTurnover> turnover,
        Mix mix,
        List<RetirementWindow> retirements,
        Vacancies vacancies,
        List<LeaveRow> leave,
        Pay pay,
        Teaching teaching) {

    public static final int SUPPRESS_BELOW = 5;

    public record Filters(Long unitId, String unitName, boolean leafUnit, String category, LocalDate from, LocalDate to) {}

    public record Summary(int headcount, int joiners, int leavers, Double turnoverRate, int retiringWithinFiveYears,
                          int approvedPosts, int vacantPosts) {}

    /** Headcount at the end of the month, with that month's joiners and leavers. */
    public record MonthPoint(String month, int headcount, int joiners, int leavers) {}

    /** Turnover rate = leavers / average of opening and closing headcount x 100; null when the average is zero. */
    public record YearTurnover(int year, int openingHeadcount, int closingHeadcount, int joiners, int leavers,
                               Double turnoverRate, List<Slice> leaversByReason) {}

    public record Slice(String key, String label, Integer count, boolean suppressed) {}

    public record Cell(String key, Integer count, boolean suppressed) {}

    /** One unit at the lowest level (where staff are posted) with its breakdown, small cells suppressed. */
    public record UnitBreakdown(Long unitId, String unitName, Integer total, boolean totalSuppressed, List<Cell> cells) {}

    public record Mix(int total, List<Slice> byCategory, List<Slice> byGradeLevel, List<Slice> byGender,
                      List<Slice> byAgeBand, List<Slice> byQualification, List<Slice> byAcademicRank,
                      List<String> genderKeys, List<UnitBreakdown> genderByUnit,
                      List<String> ageBandKeys, List<UnitBreakdown> ageBandByUnit) {}

    /** Staff reaching their statutory retirement date within {@code yearsAhead} years (and not within one year fewer). */
    public record RetirementWindow(int yearsAhead, String label, LocalDate from, LocalDate to, int academic, int nonAcademic, int total) {}

    public record Vacancies(int approved, int filled, int vacant, int over, List<VacancyUnit> units) {}

    public record VacancyUnit(Long unitId, String unitName, int approved, int filled, int vacant, int over) {}

    public record LeaveRow(String type, String label, long days, long requests) {}

    /** Pay by unit and month. Units are the level just below the selected unit (or the top units when none is selected). */
    public record Pay(List<String> months, List<UnitRef> units, List<CostRow> rows, BigDecimal totalPayrollGross,
                      BigDecimal totalEmployerCost, BigDecimal totalOvertime) {}

    public record UnitRef(Long id, String name) {}

    public record CostRow(String month, Long unitId, String unitName, BigDecimal payrollGross, BigDecimal employerCost,
                          long payslips, BigDecimal overtimeAmount, BigDecimal overtimeHours, long overtimeClaims) {}

    public record Teaching(String semester, List<TeachingRow> rows, int lecturers, double totalHours, int totalNorm,
                           Double averageHours) {}

    public record TeachingRow(Long departmentId, String departmentName, String facultyName, int lecturers, int unavailable,
                              int offerings, int unassignedOfferings, double totalHours, int totalNorm, Double averageHours,
                              int overloaded, int underloaded) {}

    /** An org unit for the filter. */
    public record UnitOption(Long id, String name, Long parentId) {}
}
