package com.uniservice.benefits;

import com.uniservice.auth.entity.User;
import com.uniservice.benefits.dto.BenefitsDtos.*;
import com.uniservice.benefits.entity.*;
import com.uniservice.benefits.repository.*;
import com.uniservice.benefits.service.BenefitsService;
import com.uniservice.benefits.service.PensionSettingsProvider;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.entity.SalaryScale;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BenefitsServiceTest {

    @Mock private PensionSettingsRepository settings;
    @Mock private PensionAccountRepository accounts;
    @Mock private BenefitPlanRepository plans;
    @Mock private BenefitEnrollmentRepository enrollments;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private SalaryScaleRepository scales;

    private BenefitsService service;
    private final LocalDate today = LocalDate.of(2027, 3, 15);
    private User hr;
    private User staffUser;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new BenefitsService(settings, new PensionSettingsProvider(settings), accounts, plans, enrollments, staffProfiles,
                runs, payslips, scales, Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("staff");
        staffUser.setFirstName("Ada");
        staffUser.setLastName("Obi");
        profile = StaffProfile.builder().user(staffUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE)
                .gradeLevel(7).gradeStep(2).dateOfFirstAppointment(LocalDate.of(2015, 6, 1)).build();
        profile.setId(10L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        lenient().when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        lenient().when(accounts.save(any(PensionAccount.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(enrollments.save(any(BenefitEnrollment.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(scales.findByGradeLevelAndGradeStep(7, 2))
                .thenReturn(Optional.of(SalaryScale.builder().gradeLevel(7).gradeStep(2).annualBasic(new BigDecimal("2400000.00")).build()));
    }

    @Test
    void saveAccount_normalisesAndValidatesRsaPin() {
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.empty());

        PensionAccountResponse r = service.saveAccount(10L, new PensionAccountRequest("Alpha Pensions", " pen 100123456789", false, null), hr);

        assertThat(r.rsaPin()).isEqualTo("PEN100123456789");
        assertThat(r.hasAccount()).isTrue();
        assertThatThrownBy(() -> service.saveAccount(10L, new PensionAccountRequest("Alpha Pensions", "12345", false, null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PEN followed by 12 digits");
    }

    @Test
    void saveAccount_exemptionNeedsReasonButNoPin() {
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.saveAccount(10L, new PensionAccountRequest(null, null, true, " "), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reason");
        PensionAccountResponse r = service.saveAccount(10L, new PensionAccountRequest(null, null, true, "Legacy scheme"), hr);
        assertThat(r.exempt()).isTrue();
    }

    @Test
    void updateMyPension_refusedWhenExempt() {
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.of(PensionAccount.builder().staffProfile(profile).exempt(true).build()));

        assertThatThrownBy(() -> service.updateMyPension(new MyPensionRequest("Alpha", "PEN100123456789"), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exempt");
    }

    @Test
    void enroll_refusesOverlappingCover() {
        BenefitPlan plan = BenefitPlan.builder().name("HMO Gold").benefitType(BenefitType.HEALTH_INSURANCE)
                .employeeMonthlyCost(BigDecimal.TEN).employerMonthlyCost(BigDecimal.TEN).active(true).build();
        plan.setId(3L);
        when(plans.findById(3L)).thenReturn(Optional.of(plan));
        when(enrollments.findByPlanAndStaffProfile(plan, profile)).thenReturn(List.of(
                BenefitEnrollment.builder().plan(plan).staffProfile(profile).startDate(LocalDate.of(2026, 1, 1)).build()));

        assertThatThrownBy(() -> service.enroll(3L, new EnrollRequest(10L, 2, today), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already covered");
    }

    @Test
    void enroll_afterPreviousCoverEnded() {
        BenefitPlan plan = BenefitPlan.builder().name("HMO Gold").benefitType(BenefitType.HEALTH_INSURANCE)
                .employeeMonthlyCost(BigDecimal.TEN).employerMonthlyCost(BigDecimal.TEN).active(true).build();
        plan.setId(3L);
        when(plans.findById(3L)).thenReturn(Optional.of(plan));
        when(enrollments.findByPlanAndStaffProfile(plan, profile)).thenReturn(List.of(
                BenefitEnrollment.builder().plan(plan).staffProfile(profile).startDate(LocalDate.of(2026, 1, 1))
                        .endDate(LocalDate.of(2026, 12, 31)).build()));

        EnrollmentResponse r = service.enroll(3L, new EnrollRequest(10L, 2, today), hr);

        assertThat(r.active()).isTrue();
        assertThat(r.dependants()).isEqualTo(2);
    }

    @Test
    void endEnrollment_cannotEndBeforeStart() {
        BenefitPlan plan = BenefitPlan.builder().name("HMO").benefitType(BenefitType.HEALTH_INSURANCE)
                .employeeMonthlyCost(BigDecimal.ZERO).employerMonthlyCost(BigDecimal.ZERO).build();
        BenefitEnrollment e = BenefitEnrollment.builder().plan(plan).staffProfile(profile).startDate(today).build();
        when(enrollments.findById(5L)).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.endEnrollment(5L, new EndEnrollmentRequest(today.minusDays(1)), hr))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.endEnrollment(5L, new EndEnrollmentRequest(today), hr).endDate()).isEqualTo(today);
    }

    @Test
    void gratuity_monthlyBasicTimesCompletedYears() {
        when(settings.findFirstByOrderByIdAsc()).thenReturn(Optional.empty()); // statutory defaults: 1 month per year, 5 years minimum

        GratuityResponse g = service.gratuity(10L, null);

        assertThat(g.completedYears()).isEqualTo(11);
        assertThat(g.monthlyBasic()).isEqualByComparingTo("200000.00");
        assertThat(g.eligible()).isTrue();
        assertThat(g.amount()).isEqualByComparingTo("2200000.00");
    }

    @Test
    void gratuity_notEligibleBeforeMinimumService() {
        when(settings.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        profile.setDateOfFirstAppointment(LocalDate.of(2024, 1, 1));

        GratuityResponse g = service.gratuity(10L, null);

        assertThat(g.completedYears()).isEqualTo(3);
        assertThat(g.eligible()).isFalse();
        assertThat(g.amount()).isZero();
    }

    @Test
    void gratuity_needsAnAppointmentDate() {
        profile.setDateOfFirstAppointment(null);

        assertThatThrownBy(() -> service.gratuity(10L, null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("first appointment");
    }

    @Test
    void remittance_groupsByPfaAndSkipsStaffWithoutPension() {
        PayrollRun run = PayrollRun.builder().period("2027-03").status(RunStatus.FINALIZED).build();
        User u2 = new User();
        u2.setFirstName("Bola");
        u2.setLastName("Ade");
        StaffProfile other = StaffProfile.builder().user(u2).staffNumber("S-2").build();
        other.setId(11L);
        Payslip a = Payslip.builder().run(run).staffProfile(profile).pensionEmployee(new BigDecimal("16000.00")).pensionEmployer(new BigDecimal("20000.00")).build();
        Payslip b = Payslip.builder().run(run).staffProfile(other).build();
        when(runs.findByPeriod("2027-03")).thenReturn(Optional.of(run));
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)).thenReturn(List.of(a, b));
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.of(PensionAccount.builder().staffProfile(profile)
                .pfaName("Alpha Pensions").rsaPin("PEN100123456789").build()));

        RemittanceResponse r = service.remittance("2027-03");

        assertThat(r.rows()).hasSize(1);
        assertThat(r.byPfa()).containsExactly(new PfaTotal("Alpha Pensions", 1, new BigDecimal("36000.00")));
        assertThat(r.total()).isEqualByComparingTo("36000.00");
        assertThat(r.runStatus()).isEqualTo(RunStatus.FINALIZED);
    }

    @Test
    void remittance_rejectsBadPeriod() {
        assertThatThrownBy(() -> service.remittance("2027-13")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mine_sumsFinalizedContributions() {
        when(settings.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.empty());
        when(enrollments.findByStaffProfileOrderByStartDateDesc(profile)).thenReturn(List.of());
        when(payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(profile, RunStatus.FINALIZED)).thenReturn(List.of(
                Payslip.builder().pensionEmployee(new BigDecimal("100")).pensionEmployer(new BigDecimal("125")).build(),
                Payslip.builder().pensionEmployee(new BigDecimal("100")).pensionEmployer(new BigDecimal("125")).build()));

        MyBenefitsResponse r = service.mine(staffUser);

        assertThat(r.pensionEmployeeToDate()).isEqualByComparingTo("200");
        assertThat(r.pensionEmployerToDate()).isEqualByComparingTo("250");
        assertThat(r.pension().hasAccount()).isFalse();
        assertThat(r.gratuity()).isNotNull();
    }

    @Test
    void forStaff_returnsTheSameSummaryForHr() {
        profile.setDateOfFirstAppointment(null); // no gratuity estimate possible: left out rather than failing
        when(accounts.findByStaffProfile(profile)).thenReturn(Optional.of(PensionAccount.builder().staffProfile(profile)
                .pfaName("Alpha Pensions").rsaPin("PEN100123456789").build()));
        when(enrollments.findByStaffProfileOrderByStartDateDesc(profile)).thenReturn(List.of());
        when(payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(profile, RunStatus.FINALIZED)).thenReturn(List.of());

        MyBenefitsResponse r = service.forStaff(10L);

        assertThat(r.pension().pfaName()).isEqualTo("Alpha Pensions");
        assertThat(r.gratuity()).isNull();
        assertThat(r.pensionEmployeeToDate()).isZero();
    }
}
