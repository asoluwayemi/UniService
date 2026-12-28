package com.uniservice.medical;

import com.uniservice.benefits.entity.BenefitEnrollment;
import com.uniservice.benefits.entity.BenefitPlan;
import com.uniservice.benefits.entity.BenefitType;
import com.uniservice.benefits.repository.BenefitEnrollmentRepository;
import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.medical.entity.*;
import com.uniservice.medical.repository.HealthInsuranceEnrolmentRepository;
import com.uniservice.medical.service.HealthInsurancePayroll;
import com.uniservice.medical.service.HealthInsurancePayslipContributor;
import com.uniservice.payroll.entity.CalcMode;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.entity.PayComponent;
import com.uniservice.payroll.repository.PayComponentRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.payroll.service.PayslipContributor.Contribution;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HealthInsurancePayrollTest {

    private static final YearMonth DEC = YearMonth.of(2026, 12);
    private static final BigDecimal BASIC = new BigDecimal("200000.00");

    @Mock private HealthInsuranceEnrolmentRepository enrolments;
    @Mock private StandingDeductionRepository standingDeductions;
    @Mock private BenefitEnrollmentRepository benefitEnrollments;
    @Mock private PayComponentRepository payComponents;
    @Mock private SalaryScaleRepository scales;

    private HealthInsurancePayroll payroll;
    private HealthInsurancePayslipContributor contributor;
    private StaffProfile ada;
    private HealthScheme nhis;
    private HealthInsuranceEnrolment enrolment;

    @BeforeEach
    void setUp() {
        payroll = new HealthInsurancePayroll(enrolments, standingDeductions, benefitEnrollments, payComponents, scales);
        contributor = new HealthInsurancePayslipContributor(payroll);
        ada = StaffProfile.builder().staffNumber("UI/1").employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(1L);
        // NHIS formal sector: 5% of basic, of which staff pay 35% (1.75% of basic) and the university the rest.
        nhis = HealthScheme.builder().name("NHIS formal sector").schemeType(InsuranceScheme.NHIS)
                .premiumBasis(PremiumBasis.PERCENT_OF_BASIC).premiumValue(new BigDecimal("5"))
                .employeeSharePercent(new BigDecimal("35")).effectiveFrom(LocalDate.of(2026, 1, 1)).build();
        nhis.setId(3L);
        enrolment = HealthInsuranceEnrolment.builder().staffProfile(ada).scheme(InsuranceScheme.NHIS).healthScheme(nhis)
                .startDate(LocalDate.of(2026, 12, 15)).build();
        enrolment.setId(7L);
        when(enrolments.findByStaffProfile(ada)).thenReturn(Optional.of(enrolment));
        when(standingDeductions.findByStaffProfileOrderByStartPeriodDesc(ada)).thenReturn(List.of());
        when(benefitEnrollments.findByStaffProfileOrderByStartDateDesc(ada)).thenReturn(List.of());
        when(payComponents.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
    }

    @Test
    void deductsTheStaffShare_andRecordsTheUniversityShareOnTop() {
        Contribution c = contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO);

        assertThat(c.lines()).singleElement().satisfies(l -> {
            assertThat(l.type()).isEqualTo(ComponentType.DEDUCTION);
            assertThat(l.amount()).isEqualByComparingTo("3500.00");
            assertThat(l.reference()).isEqualTo("HEALTH_INS:7");
            assertThat(l.name()).contains("NHIS formal sector");
        });
        assertThat(c.employerBenefits()).isEqualByComparingTo("6500.00");
    }

    @Test
    void fixedPremium_isTheSameWhateverTheBasic() {
        nhis.setPremiumBasis(PremiumBasis.FIXED);
        nhis.setPremiumValue(new BigDecimal("12000"));
        nhis.setEmployeeSharePercent(new BigDecimal("50"));

        assertThat(contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO).lines().get(0).amount()).isEqualByComparingTo("6000.00");
    }

    @Test
    void nothingBeforeTheCoverStarts_afterItEnds_orForStaffWhoLeft() {
        assertThat(contributor.contribute(ada, YearMonth.of(2026, 11), BASIC, BigDecimal.ZERO).lines()).isEmpty();

        enrolment.setEndDate(LocalDate.of(2026, 12, 31));
        assertThat(contributor.contribute(ada, YearMonth.of(2027, 1), BASIC, BigDecimal.ZERO).lines()).isEmpty();

        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThat(contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO).lines()).isEmpty();
    }

    @Test
    void enrolmentsRecordedByHandWithoutAScheme_areNotDeducted() {
        enrolment.setHealthScheme(null);
        assertThat(contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO)).isEqualTo(Contribution.none());
    }

    @Test
    void manualStandingDeduction_isFlagged_andTheSchemeDeductionIsLeftOut() {
        StandingDeduction manual = StandingDeduction.builder().staffProfile(ada).name("NHIS contribution")
                .monthlyAmount(new BigDecimal("3000")).startPeriod("2026-01").build();
        when(standingDeductions.findByStaffProfileOrderByStartPeriodDesc(ada)).thenReturn(List.of(manual));

        assertThat(payroll.manualDeductions(ada, DEC)).containsExactly("Standing deduction: NHIS contribution");
        assertThat(contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO)).isEqualTo(Contribution.none());
        assertThat(payroll.charge(ada, DEC, BASIC)).get().satisfies(c -> assertThat(c.deducted()).isFalse());

        manual.setEndPeriod("2026-11");
        assertThat(contributor.contribute(ada, DEC, BASIC, BigDecimal.ZERO).lines()).hasSize(1);
    }

    @Test
    void healthBenefitPlanOrGlobalComponent_alsoCountAsManualDeductions() {
        BenefitPlan plan = BenefitPlan.builder().name("Staff HMO").benefitType(BenefitType.HEALTH_INSURANCE)
                .employeeMonthlyCost(new BigDecimal("2500")).employerMonthlyCost(BigDecimal.ZERO).build();
        when(benefitEnrollments.findByStaffProfileOrderByStartDateDesc(ada)).thenReturn(List.of(
                BenefitEnrollment.builder().plan(plan).staffProfile(ada).startDate(LocalDate.of(2026, 1, 1)).build()));
        when(payComponents.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(
                PayComponent.builder().name("Health levy").componentType(ComponentType.DEDUCTION).calcMode(CalcMode.FIXED).value(BigDecimal.ONE).build(),
                PayComponent.builder().name("Housing allowance").componentType(ComponentType.ALLOWANCE).calcMode(CalcMode.FIXED).value(BigDecimal.ONE).build(),
                PayComponent.builder().name("Union levy").componentType(ComponentType.DEDUCTION).calcMode(CalcMode.FIXED).value(BigDecimal.ONE).build()));

        assertThat(payroll.manualDeductions(ada, DEC))
                .containsExactly("Benefit plan: Staff HMO", "Pay component for all staff: Health levy");
    }
}
