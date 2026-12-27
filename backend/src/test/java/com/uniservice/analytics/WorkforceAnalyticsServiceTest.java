package com.uniservice.analytics;

import com.uniservice.analytics.dto.WorkforceAnalytics;
import com.uniservice.analytics.dto.WorkforceAnalytics.*;
import com.uniservice.analytics.repository.WorkforceQueries;
import com.uniservice.analytics.repository.WorkforceQueries.*;
import com.uniservice.analytics.service.WorkforceAnalyticsService;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.teaching.dto.TeachingDtos.RollUp;
import com.uniservice.teaching.dto.TeachingDtos.RollUpRow;
import com.uniservice.teaching.dto.TeachingDtos.SemesterResponse;
import com.uniservice.teaching.service.TeachingLoadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkforceAnalyticsServiceTest {

    @Mock private WorkforceQueries queries;
    @Mock private TeachingLoadService teaching;

    private final LocalDate today = LocalDate.of(2027, 6, 15);
    private MutableClock clock;
    private WorkforceAnalyticsService service;

    // University (1) > Faculty of Science (2) > Physics (3), Chemistry (4); University > Registry (5)
    private static final List<UnitRow> UNITS = List.of(
            new UnitRow(1L, "University", null, true),
            new UnitRow(2L, "Faculty of Science", 1L, true),
            new UnitRow(3L, "Physics", 2L, true),
            new UnitRow(4L, "Chemistry", 2L, true),
            new UnitRow(5L, "Registry", 1L, true),
            new UnitRow(6L, "Old unit", 1L, false));

    @BeforeEach
    void setUp() {
        clock = new MutableClock(today.atTime(9, 0).toInstant(ZoneOffset.UTC));
        RetirementProperties props = new RetirementProperties();
        service = new WorkforceAnalyticsService(queries, new RetirementRule(props), props, teaching, clock);
        when(queries.units()).thenReturn(UNITS);
        when(teaching.rollUp(any(), any(), any(), anyBoolean())).thenThrow(new NoSuchElementException("No current semester"));
    }

    private WorkforceAnalytics run(Long unitId, StaffCategory category, boolean pay) {
        return service.analytics(unitId, category, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 12, 31), pay, null);
    }

    @Test
    void headcountOverTimeFollowsHiresAndExitsAndTurnoverIsPerYear() {
        when(queries.hiresByMonth(any())).thenReturn(List.of(
                new MonthCount(2020, 1, 10), new MonthCount(2025, 3, 2), new MonthCount(2026, 7, 3)));
        when(queries.exitsByMonth(any())).thenReturn(List.of(
                new ExitCount(2025, 5, "RESIGNATION", 1), new ExitCount(2026, 2, "RETIREMENT", 1)));

        WorkforceAnalytics a = run(null, null, false);

        assertThat(a.headcount()).hasSize(24);
        assertThat(a.headcount().get(0)).isEqualTo(new MonthPoint("2025-01", 10, 0, 0));
        assertThat(a.headcount().get(2)).isEqualTo(new MonthPoint("2025-03", 12, 2, 0));
        assertThat(a.headcount().get(4)).isEqualTo(new MonthPoint("2025-05", 11, 0, 1));
        assertThat(a.headcount().get(13)).isEqualTo(new MonthPoint("2026-02", 10, 0, 1));
        assertThat(a.headcount().get(23).headcount()).isEqualTo(13);

        assertThat(a.turnover()).hasSize(2);
        YearTurnover y2025 = a.turnover().get(0);
        assertThat(y2025.openingHeadcount()).isEqualTo(10);
        assertThat(y2025.closingHeadcount()).isEqualTo(11);
        assertThat(y2025.joiners()).isEqualTo(2);
        assertThat(y2025.leavers()).isEqualTo(1);
        assertThat(y2025.turnoverRate()).isEqualTo(9.5); // 1 / 10.5
        assertThat(y2025.leaversByReason()).containsExactly(new Slice("RESIGNATION", "Resignation", 1, false));
        YearTurnover y2026 = a.turnover().get(1);
        assertThat(y2026.turnoverRate()).isEqualTo(8.3); // 1 / 12
        assertThat(y2026.leaversByReason()).extracting(Slice::label).containsExactly("Retirement");

        assertThat(a.summary().joiners()).isEqualTo(5);
        assertThat(a.summary().leavers()).isEqualTo(2);
        assertThat(a.summary().turnoverRate()).isEqualTo(17.4); // 2 / 11.5
    }

    @Test
    void staffMixCountsEachDimension() {
        when(queries.currentMix(any(), eq(today))).thenReturn(List.of(
                new MixCount(3L, "ACADEMIC", "MALE", WorkforceQueries.AGE_30S, 6),
                new MixCount(3L, "ACADEMIC", "FEMALE", WorkforceQueries.AGE_40S, 7),
                new MixCount(5L, "NON_ACADEMIC", "FEMALE", WorkforceQueries.AGE_50S, 9),
                new MixCount(null, "NON_ACADEMIC", null, WorkforceQueries.NOT_RECORDED, 2)));
        when(queries.currentByGrade(any())).thenReturn(List.of(new KeyCount("12", 4), new KeyCount("7", 9), new KeyCount(null, 11)));
        when(queries.currentByQualification(any())).thenReturn(List.of(new KeyCount("5", 3), new KeyCount("3", 10), new KeyCount("0", 11)));
        when(queries.currentAcademicByDesignation(any())).thenReturn(List.of(
                new KeyCount("Senior Lecturer", 5), new KeyCount("Professor", 2), new KeyCount("Lecturer  I", 4), new KeyCount("Lecturer 1", 2)));

        Mix mix = run(null, null, false).mix();

        assertThat(mix.total()).isEqualTo(24);
        assertThat(mix.byCategory()).extracting(Slice::label, Slice::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Academic", 13), org.assertj.core.groups.Tuple.tuple("Non academic", 11));
        assertThat(mix.byGender()).extracting(Slice::key, Slice::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("MALE", 6), org.assertj.core.groups.Tuple.tuple("FEMALE", 16),
                        org.assertj.core.groups.Tuple.tuple("Not recorded", 2)); // whole university: totals are not suppressed
        assertThat(mix.byAgeBand()).extracting(Slice::key).containsExactly("30-39", "40-49", "50-59", "Not recorded");
        assertThat(mix.byGradeLevel()).extracting(Slice::label).containsExactly("Grade level 7", "Grade level 12", "Not recorded");
        assertThat(mix.byQualification()).extracting(Slice::label, Slice::count).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Doctorate", 3), org.assertj.core.groups.Tuple.tuple("First degree / HND", 10),
                org.assertj.core.groups.Tuple.tuple("Not recorded", 11));
        assertThat(mix.byAcademicRank()).extracting(Slice::key, Slice::count).containsExactly(
                org.assertj.core.groups.Tuple.tuple("LECTURER_I", 6), org.assertj.core.groups.Tuple.tuple("SENIOR_LECTURER", 5),
                org.assertj.core.groups.Tuple.tuple("PROFESSOR", 2));
        assertThat(mix.genderByUnit()).extracting(UnitBreakdown::unitName).containsExactly("Physics", "Registry", "Unassigned");
    }

    @Test
    void smallGenderAndAgeGroupsAtUnitLevelAreShownAsUnderFive() {
        when(queries.currentMix(any(), any())).thenReturn(List.of(
                new MixCount(4L, "ACADEMIC", "MALE", WorkforceQueries.AGE_30S, 7),
                new MixCount(4L, "ACADEMIC", "FEMALE", WorkforceQueries.AGE_30S, 8),
                new MixCount(4L, "ACADEMIC", "OTHER", WorkforceQueries.AGE_40S, 1),
                new MixCount(5L, "NON_ACADEMIC", "FEMALE", WorkforceQueries.AGE_50S, 3)));

        Mix mix = run(null, null, false).mix();

        UnitBreakdown chemistry = mix.genderByUnit().get(0);
        assertThat(chemistry.unitName()).isEqualTo("Chemistry");
        assertThat(chemistry.total()).isEqualTo(16);
        // OTHER (1) is hidden, and so is the next smallest (MALE), or it could be worked out from the total.
        assertThat(chemistry.cells()).containsExactly(
                new Cell("MALE", null, true), new Cell("FEMALE", 8, false), new Cell("OTHER", null, true), new Cell("Not recorded", 0, false));
        UnitBreakdown chemistryAge = mix.ageBandByUnit().get(0);
        assertThat(chemistryAge.cells()).filteredOn(Cell::suppressed).extracting(Cell::key).containsExactly("30-39", "40-49");

        UnitBreakdown registry = mix.genderByUnit().get(1);
        assertThat(registry.total()).isNull();
        assertThat(registry.totalSuppressed()).isTrue();
        assertThat(registry.cells()).filteredOn(Cell::suppressed).extracting(Cell::key).containsExactly("FEMALE");
        // whole-university totals are not at the lowest level
        assertThat(mix.byGender()).noneMatch(Slice::suppressed);
    }

    @Test
    void totalsForALowestLevelUnitAreSuppressedToo() {
        when(queries.currentMix(any(), any())).thenReturn(List.of(
                new MixCount(3L, "ACADEMIC", "MALE", WorkforceQueries.AGE_30S, 9),
                new MixCount(3L, "ACADEMIC", "FEMALE", WorkforceQueries.AGE_60_PLUS, 2)));

        WorkforceAnalytics a = run(3L, null, false);

        assertThat(a.filters().leafUnit()).isTrue();
        assertThat(a.mix().byGender()).containsExactly(new Slice("MALE", "Male", null, true), new Slice("FEMALE", "Female", null, true));
        assertThat(a.mix().byAgeBand()).allMatch(Slice::suppressed);
        assertThat(a.mix().total()).isEqualTo(11);
    }

    @Test
    void aUnitFilterCoversItsSubUnitsAndTheCategory() {
        run(2L, StaffCategory.ACADEMIC, false);

        ArgumentCaptor<Scope> scope = ArgumentCaptor.forClass(Scope.class);
        verify(queries).hiresByMonth(scope.capture());
        assertThat(scope.getValue().unitIds()).containsExactlyInAnyOrder(2L, 3L, 4L);
        assertThat(scope.getValue().category()).isEqualTo(StaffCategory.ACADEMIC);
        verify(queries).currentMix(argThat(s -> s.unitIds().equals(Set.of(2L, 3L, 4L))), any());
        verify(queries).posts(argThat(s -> s.unitIds().equals(Set.of(2L, 3L, 4L))));
    }

    @Test
    void noUnitFilterMeansEveryoneIncludingUnassignedStaff() {
        WorkforceAnalytics a = run(null, null, false);
        verify(queries).hiresByMonth(argThat(s -> s.unitIds() == null && s.category() == null));
        assertThat(a.filters().unitName()).isNull();
        assertThat(a.filters().leafUnit()).isFalse();
    }

    @Test
    void anUnknownUnitIsNotFoundAndABackwardsRangeIsRejected() {
        assertThatThrownBy(() -> run(99L, null, false)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.analytics(null, null, LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 1), false, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.analytics(null, null, LocalDate.of(2000, 1, 1), LocalDate.of(2026, 1, 1), false, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void payDataIsLeftOutForViewersWithoutThePayPermission() {
        WorkforceAnalytics a = run(null, null, false);

        assertThat(a.payVisible()).isFalse();
        assertThat(a.pay()).isNull();
        verify(queries, never()).payrollByPeriodAndUnit(any(), any(), any());
        verify(queries, never()).overtimeByPeriodAndUnit(any(), any(), any());
    }

    @Test
    void payIsRolledUpToTheLevelBelowTheUniversityByMonth() {
        when(queries.payrollByPeriodAndUnit(any(), eq("2025-01"), eq("2026-12"))).thenReturn(List.of(
                new CostCount("2026-01", 3L, new BigDecimal("1000"), new BigDecimal("1200"), 2),
                new CostCount("2026-01", 4L, new BigDecimal("500"), new BigDecimal("600"), 1),
                new CostCount("2026-01", 5L, new BigDecimal("300"), new BigDecimal("330"), 1)));
        when(queries.overtimeByPeriodAndUnit(any(), any(), any())).thenReturn(List.of(
                new CostCount("2026-01", 3L, new BigDecimal("80"), new BigDecimal("4"), 1),
                new CostCount("2026-02", null, new BigDecimal("20"), new BigDecimal("1"), 1)));

        Pay pay = run(null, null, true).pay();

        assertThat(pay.months()).hasSize(24).startsWith("2025-01").endsWith("2026-12");
        assertThat(pay.rows()).extracting(CostRow::month, CostRow::unitName, CostRow::payrollGross, CostRow::overtimeAmount).containsExactly(
                org.assertj.core.groups.Tuple.tuple("2026-01", "Faculty of Science", new BigDecimal("1500"), new BigDecimal("80")),
                org.assertj.core.groups.Tuple.tuple("2026-01", "Registry", new BigDecimal("300"), BigDecimal.ZERO),
                org.assertj.core.groups.Tuple.tuple("2026-02", "Unassigned", BigDecimal.ZERO, new BigDecimal("20")));
        assertThat(pay.rows().get(0).payslips()).isEqualTo(3);
        assertThat(pay.rows().get(0).employerCost()).isEqualByComparingTo("1800");
        assertThat(pay.totalPayrollGross()).isEqualByComparingTo("1800");
        assertThat(pay.totalOvertime()).isEqualByComparingTo("100");
        assertThat(pay.units()).extracting(UnitRef::name).containsExactly("Faculty of Science", "Registry", "Unassigned");
    }

    @Test
    void payWithinAFacultyIsShownPerDepartment() {
        when(queries.payrollByPeriodAndUnit(any(), any(), any())).thenReturn(List.of(
                new CostCount("2026-03", 3L, new BigDecimal("1000"), new BigDecimal("1100"), 2),
                new CostCount("2026-03", 2L, new BigDecimal("400"), new BigDecimal("440"), 1)));

        Pay pay = run(2L, null, true).pay();

        assertThat(pay.rows()).extracting(CostRow::unitName).containsExactly("Faculty of Science", "Physics");
    }

    @Test
    void retirementsAheadUseTheRetirementRule() {
        when(queries.retirementCandidates(any(), any(), any())).thenReturn(List.of(
                // turns 65 on 2027-09-01: within a year
                new RetirementCandidate(1L, 5L, "NON_ACADEMIC", "FULL_TIME", "Registrar", null, LocalDate.of(1962, 9, 1), null, LocalDate.of(1995, 1, 1)),
                // professor, 70 on 2029-01-01: one to two years
                new RetirementCandidate(2L, 3L, "ACADEMIC", "FULL_TIME", "Professor", null, LocalDate.of(1959, 1, 1), null, LocalDate.of(1990, 1, 1)),
                // 35 years of service on 2031-05-01: three to four years
                new RetirementCandidate(3L, 3L, "ACADEMIC", "FULL_TIME", "Lecturer I", null, LocalDate.of(1975, 1, 1), LocalDate.of(1996, 5, 1), LocalDate.of(2000, 1, 1)),
                // contract staff have no statutory retirement date
                new RetirementCandidate(4L, 5L, "NON_ACADEMIC", "CONTRACT", "Driver", null, LocalDate.of(1962, 9, 1), null, LocalDate.of(2020, 1, 1)),
                // a professor at 64 retires at 70: beyond five years
                new RetirementCandidate(5L, 3L, "ACADEMIC", "FULL_TIME", "Professor", null, LocalDate.of(1963, 1, 1), null, LocalDate.of(1990, 1, 1))));

        WorkforceAnalytics a = run(null, null, false);

        assertThat(a.retirements()).extracting(RetirementWindow::label, RetirementWindow::academic, RetirementWindow::nonAcademic).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Within 1 year", 0, 1),
                org.assertj.core.groups.Tuple.tuple("1 to 2 years", 1, 0),
                org.assertj.core.groups.Tuple.tuple("2 to 3 years", 0, 0),
                org.assertj.core.groups.Tuple.tuple("3 to 4 years", 1, 0),
                org.assertj.core.groups.Tuple.tuple("4 to 5 years", 0, 0));
        assertThat(a.summary().retiringWithinFiveYears()).isEqualTo(3);
        // candidates: born on or before 2032-06-15 minus 65 years, or in service since 2032-06-15 minus 35 years
        verify(queries).retirementCandidates(any(), eq(LocalDate.of(1967, 6, 15)), eq(LocalDate.of(1997, 6, 15)));
    }

    @Test
    void vacanciesCompareApprovedPostsWithHolders() {
        when(queries.posts(any())).thenReturn(List.of(
                new PostCount(3L, "ACADEMIC", "Lecturer I", 3),
                new PostCount(3L, "ACADEMIC", "Professor", 1),
                new PostCount(5L, "NON_ACADEMIC", "Clerk", 1)));
        when(queries.holders(any())).thenReturn(List.of(
                new HolderCount(3L, " lecturer  i ", 1), new HolderCount(3L, "Professor", 1), new HolderCount(5L, "Clerk", 2)));

        Vacancies v = run(null, null, false).vacancies();

        assertThat(v.approved()).isEqualTo(5);
        assertThat(v.filled()).isEqualTo(4);
        assertThat(v.vacant()).isEqualTo(2);
        assertThat(v.over()).isEqualTo(1);
        assertThat(v.units()).extracting(VacancyUnit::unitName, VacancyUnit::vacant, VacancyUnit::over).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Physics", 2, 0), org.assertj.core.groups.Tuple.tuple("Registry", 0, 1));
    }

    @Test
    void leaveDaysAreListedByType() {
        when(queries.leaveByType(any(), eq(LocalDate.of(2025, 1, 1)), eq(LocalDate.of(2026, 12, 31)))).thenReturn(List.of(
                new LeaveCount("SICK", 12, 4), new LeaveCount("ANNUAL", 300, 20)));

        assertThat(run(null, null, false).leave()).containsExactly(
                new LeaveRow("ANNUAL", "Annual", 300, 20), new LeaveRow("SICK", "Sick", 12, 4));
    }

    @Test
    void teachingLoadComesFromTheRollUpWithinTheUnit() {
        reset(teaching);
        SemesterResponse sem = new SemesterResponse(1L, 1L, "2026/2027", "FIRST", "2026/2027 First semester",
                LocalDate.of(2026, 10, 1), LocalDate.of(2027, 2, 28), true);
        when(teaching.rollUp(isNull(), isNull(), any(), eq(true))).thenReturn(new RollUp(sem, List.of(
                new RollUpRow(3L, "Physics", 2L, "Faculty of Science", 5, 1, 10, 1, 40.0, 48, 1, 2),
                new RollUpRow(9L, "History", 8L, "Arts", 3, 0, 4, 0, 30.0, 36, 0, 0))));

        Teaching t = run(2L, null, false).teaching();

        assertThat(t.semester()).isEqualTo("2026/2027 First semester");
        assertThat(t.rows()).extracting(TeachingRow::departmentName).containsExactly("Physics");
        assertThat(t.rows().get(0).averageHours()).isEqualTo(10.0); // 40 hours / 4 available lecturers
        assertThat(t.lecturers()).isEqualTo(5);
    }

    @Test
    void teachingIsLeftOutWithoutASemesterOrForNonAcademicStaff() {
        assertThat(run(null, null, false).teaching()).isNull();
        reset(teaching);
        assertThat(run(null, StaffCategory.NON_ACADEMIC, false).teaching()).isNull();
        verifyNoInteractions(teaching);
    }

    @Test
    void resultsAreCachedBrieflyPerFilterAndPayVisibility() {
        WorkforceAnalytics first = run(null, null, false);
        assertThat(run(null, null, false)).isSameAs(first);
        verify(queries, times(1)).hiresByMonth(any());

        WorkforceAnalytics withPay = run(null, null, true);
        assertThat(withPay).isNotSameAs(first);
        assertThat(withPay.pay()).isNotNull();

        clock.advance(Duration.ofMinutes(6));
        assertThat(run(null, null, false)).isNotSameAs(first);
        verify(queries, times(3)).hiresByMonth(any());
    }

    @Test
    void theUnitListHasActiveUnitsOnly() {
        assertThat(service.units()).extracting(UnitOption::name).doesNotContain("Old unit").hasSize(5);
    }

    /** A clock the test can move forward. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) { this.now = now; }

        void advance(Duration d) { now = now.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
