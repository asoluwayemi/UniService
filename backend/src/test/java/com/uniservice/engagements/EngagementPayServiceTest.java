package com.uniservice.engagements;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.engagements.config.EngagementProperties;
import com.uniservice.engagements.dto.EngagementDtos.*;
import com.uniservice.engagements.entity.*;
import com.uniservice.engagements.repository.EngagementRepository;
import com.uniservice.engagements.repository.EngagementWorkRepository;
import com.uniservice.engagements.service.EngagementPayService;
import com.uniservice.engagements.service.EngagementService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EngagementPayServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private EngagementRepository engagements;
    @Mock private EngagementWorkRepository work;
    @Mock private AttendanceRecordRepository attendance;
    @Mock private EngagementService engagementService;

    private EngagementPayService service;
    private OrgUnit works;
    private long nextId = 1;

    @BeforeEach
    void setUp() {
        service = new EngagementPayService(engagements, work, attendance, engagementService, new EngagementProperties(),
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        works = OrgUnit.builder().name("Works").build();
        works.setId(5L);
        lenient().when(work.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void dailyPayUsesEnteredDaysOrElseAttendanceAndFlagsMissingOnes() {
        Engagement entered = engagement("Ade", PayBasis.DAILY, "5000", LocalDate.of(2026, 11, 1), LocalDate.of(2027, 3, 31));
        Engagement clocked = engagement("Bola", PayBasis.DAILY, "4000", LocalDate.of(2026, 11, 10), LocalDate.of(2027, 3, 31));
        Engagement missing = engagement("Chi", PayBasis.PER_SESSION, "15000", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 1, 31));
        when(engagements.overlapping(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))).thenReturn(List.of(entered, clocked, missing));
        when(work.findByPeriod("2026-11")).thenReturn(List.of(EngagementWork.builder().engagement(entered).period("2026-11").units(new BigDecimal("18")).build()));
        // Bola clocked in on 3 days in the engagement (one twice) and once before it started.
        when(attendance.findByWorkDateBetween(any(), any())).thenReturn(List.of(
                clock(clocked, 9), clock(clocked, 10), clock(clocked, 11), clock(clocked, 11), clock(clocked, 12)));

        Schedule s = service.schedule("2026-11");

        assertThat(s.rows()).extracting(ScheduleRow::staffName, ScheduleRow::unitsSource, r -> r.amount().toPlainString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Ade", "ENTERED", "90000.00"),
                        org.assertj.core.groups.Tuple.tuple("Bola", "ATTENDANCE", "12000.00"),
                        org.assertj.core.groups.Tuple.tuple("Chi", "MISSING", "0.00"));
        assertThat(s.total()).isEqualByComparingTo("102000");
        assertThat(s.missingEntries()).isEqualTo(1);
        assertThat(s.payrollNote()).contains("not added to payroll");
    }

    @Test
    void monthlyContractsArePaidProRataInTheirFirstAndLastMonth() {
        Engagement e = engagement("Dayo", PayBasis.MONTHLY, "300000", LocalDate.of(2026, 11, 16), LocalDate.of(2027, 5, 15));
        when(engagements.overlapping(any(), any())).thenReturn(List.of(e));

        ScheduleRow nov = service.schedule("2026-11").rows().get(0);
        assertThat(nov.unitsSource()).isEqualTo("PRORATED");
        assertThat(nov.amount()).isEqualByComparingTo("150000.00"); // 15 of 30 days

        ScheduleRow dec = service.schedule("2026-12").rows().get(0);
        assertThat(dec.unitsSource()).isEqualTo("FULL_MONTH");
        assertThat(dec.amount()).isEqualByComparingTo("300000.00");
        verifyNoInteractions(attendance);
    }

    @Test
    void someoneAlsoOnAPayrollGradeIsFlagged() {
        Engagement e = engagement("Efe", PayBasis.MONTHLY, "100000", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 31));
        e.getStaffProfile().setGradeLevel(7);
        e.getStaffProfile().setGradeStep(2);
        when(engagements.overlapping(any(), any())).thenReturn(List.of(e));

        assertThat(service.schedule("2026-12").rows().get(0).note()).contains("Also on payroll (grade 7 step 2)");
    }

    @Test
    void enteredDaysCannotExceedTheDaysTheEngagementCovers() {
        Engagement e = engagement("Femi", PayBasis.DAILY, "5000", LocalDate.of(2026, 12, 10), LocalDate.of(2027, 2, 28));
        when(engagements.findById(e.getId())).thenReturn(Optional.of(e));
        when(work.findByEngagementAndPeriod(e, "2026-12")).thenReturn(Optional.empty());
        User hr = User.builder().username("hr").build();

        assertThatThrownBy(() -> service.saveWork(new WorkInput(e.getId(), "2026-12", new BigDecimal("23"), null), hr))
                .hasMessageContaining("only 22 day(s)");
        assertThatThrownBy(() -> service.saveWork(new WorkInput(e.getId(), "2027-01", new BigDecimal("5"), null), hr))
                .hasMessageContaining("not started");

        ScheduleRow r = service.saveWork(new WorkInput(e.getId(), "2026-12", new BigDecimal("8"), "Site cleanup"), hr);
        assertThat(r.amount()).isEqualByComparingTo("40000.00");
        assertThat(r.note()).isEqualTo("Site cleanup");
    }

    @Test
    void monthlyEngagementsTakeNoDaysWorked() {
        Engagement e = engagement("Gbenga", PayBasis.MONTHLY, "100000", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 31));
        when(engagements.findById(e.getId())).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.saveWork(new WorkInput(e.getId(), "2026-12", BigDecimal.ONE, null), User.builder().username("hr").build()))
                .hasMessageContaining("monthly amount");
    }

    @Test
    void theCsvEscapesTextAndEndsWithATotal() {
        Engagement e = engagement("Ifeoma, Jr", PayBasis.MONTHLY, "100000", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 31));
        e.setFundingSource("=TETFund");
        when(engagements.overlapping(any(), any())).thenReturn(List.of(e));

        String csv = new String(service.scheduleCsv("2026-12"), StandardCharsets.UTF_8);

        assertThat(csv).startsWith("Month,Staff number,Name,");
        assertThat(csv).contains("\"Ifeoma, Jr\"").contains(",'=TETFund,").contains("Full month");
        assertThat(csv.strip().lines().reduce((a, b) -> b).orElseThrow()).contains("Total").contains("100000.00");
    }

    @Test
    void theReportCountsRunningEngagementsByUnitAndType() {
        Engagement a = engagement("A", PayBasis.MONTHLY, "100", TODAY.minusDays(10), TODAY.plusDays(20));
        Engagement b = engagement("B", PayBasis.DAILY, "100", TODAY.minusDays(10), TODAY.plusDays(200));
        Engagement later = engagement("C", PayBasis.DAILY, "100", TODAY.plusDays(5), TODAY.plusDays(50));
        when(engagements.findAllByOrderByEndDateDescIdDesc()).thenReturn(List.of(a, b, later));
        when(engagements.overlapping(any(), any())).thenReturn(List.of());
        when(engagementService.successors(any())).thenReturn(java.util.Map.of());
        when(engagementService.toResponse(any(), any())).thenAnswer(inv -> {
            Engagement e = inv.getArgument(0);
            return new EngagementResponse(e.getId(), null, e.getStaffProfile().getStaffNumber(), null, e.getEngagementType(), null, null,
                    null, null, e.getStartDate(), e.getEndDate(), e.getPayBasis(), e.getRate(), null, null, e.getStatus(), "ACTIVE", 0,
                    null, null, false, null, null, null, null, null, null, null, null, false, null);
        });

        Report r = service.report("2026-12");

        assertThat(r.activeTotal()).isEqualTo(2);
        assertThat(r.activeByUnitAndType()).extracting(CountRow::unitName, CountRow::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Works", 2L));
        assertThat(r.expiring()).extracting(EngagementResponse::staffName).containsExactly("A", "C");
    }

    // ---- helpers ----

    private Engagement engagement(String name, PayBasis basis, String rate, LocalDate start, LocalDate end) {
        StaffProfile p = StaffProfile.builder().staffNumber(name).user(User.builder().username(name.toLowerCase()).firstName(name).lastName("").build()).build();
        p.setId(nextId + 1000);
        Engagement e = Engagement.builder().staffProfile(p).engagementType(EngagementType.CASUAL).orgUnit(works).roleTitle("Helper")
                .startDate(start).endDate(end).payBasis(basis).rate(new BigDecimal(rate)).fundingSource("Works budget").build();
        e.setId(nextId++);
        return e;
    }

    private static AttendanceRecord clock(Engagement e, int day) {
        return AttendanceRecord.builder().staffProfile(e.getStaffProfile()).workDate(LocalDate.of(2026, 11, day))
                .clockIn(Instant.EPOCH).build();
    }
}
