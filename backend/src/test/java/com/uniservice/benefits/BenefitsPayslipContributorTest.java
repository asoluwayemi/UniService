package com.uniservice.benefits;

import com.uniservice.benefits.entity.*;
import com.uniservice.benefits.repository.BenefitEnrollmentRepository;
import com.uniservice.benefits.repository.PensionAccountRepository;
import com.uniservice.benefits.repository.PensionSettingsRepository;
import com.uniservice.benefits.service.BenefitsPayslipContributor;
import com.uniservice.benefits.service.PensionSettingsProvider;
import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor.Contribution;
import com.uniservice.payroll.service.PayslipContributor.Line;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BenefitsPayslipContributorTest {

    @Mock private PensionSettingsRepository settings;
    @Mock private PensionAccountRepository accounts;
    @Mock private BenefitEnrollmentRepository enrollments;

    private BenefitsPayslipContributor contributor;
    private StaffProfile staff;
    private final YearMonth march = YearMonth.of(2027, 3);
    private final BigDecimal basic = new BigDecimal("200000.00");
    private final BigDecimal allowances = new BigDecimal("50000.00");

    @BeforeEach
    void setUp() {
        contributor = new BenefitsPayslipContributor(new PensionSettingsProvider(settings), accounts, enrollments);
        staff = StaffProfile.builder().staffNumber("S-1").build();
        staff.setId(10L);
        lenient().when(enrollments.findByStaffProfileOrderByStartDateDesc(staff)).thenReturn(List.of());
    }

    private void settings(PensionBasis basis) {
        when(settings.findFirstByOrderByIdAsc()).thenReturn(Optional.of(PensionSettings.builder()
                .employeeRate(new BigDecimal("8.00")).employerRate(new BigDecimal("10.00")).basis(basis)
                .gratuityMonthsPerYear(BigDecimal.ONE).gratuityMinYears(5).build()));
    }

    private void account(boolean exempt) {
        when(accounts.findByStaffProfile(staff)).thenReturn(Optional.of(PensionAccount.builder().staffProfile(staff)
                .pfaName("Alpha Pensions").rsaPin("PEN100123456789").exempt(exempt).build()));
    }

    private BenefitEnrollment enrollment(String plan, String employee, String employer, LocalDate start, LocalDate end) {
        BenefitPlan p = BenefitPlan.builder().name(plan).benefitType(BenefitType.HEALTH_INSURANCE)
                .employeeMonthlyCost(new BigDecimal(employee)).employerMonthlyCost(new BigDecimal(employer)).build();
        return BenefitEnrollment.builder().plan(p).staffProfile(staff).startDate(start).endDate(end).build();
    }

    @Test
    void pensionOnBasicAndAllowances_byDefaultBasis() {
        settings(PensionBasis.BASIC_AND_ALLOWANCES);
        account(false);

        Contribution c = contributor.contribute(staff, march, basic, allowances);

        assertThat(c.employeePension()).isEqualByComparingTo("20000.00");
        assertThat(c.employerPension()).isEqualByComparingTo("25000.00");
        assertThat(c.lines()).containsExactly(new Line("Pension (8%)", ComponentType.DEDUCTION, new BigDecimal("20000.00")));
    }

    @Test
    void pensionOnBasicOnly() {
        settings(PensionBasis.BASIC);
        account(false);

        Contribution c = contributor.contribute(staff, march, basic, allowances);

        assertThat(c.employeePension()).isEqualByComparingTo("16000.00");
        assertThat(c.employerPension()).isEqualByComparingTo("20000.00");
    }

    @Test
    void noPension_withoutAccountOrWhenExempt() {
        when(accounts.findByStaffProfile(staff)).thenReturn(Optional.empty());
        assertThat(contributor.contribute(staff, march, basic, allowances).lines()).isEmpty();

        account(true);
        Contribution exempt = contributor.contribute(staff, march, basic, allowances);
        assertThat(exempt.lines()).isEmpty();
        assertThat(exempt.employerPension()).isZero();
        verifyNoInteractions(settings);
    }

    @Test
    void benefitPremiums_onlyForCoverInTheMonth() {
        when(accounts.findByStaffProfile(staff)).thenReturn(Optional.empty());
        when(enrollments.findByStaffProfileOrderByStartDateDesc(staff)).thenReturn(List.of(
                enrollment("HMO Gold", "3000", "12000", LocalDate.of(2027, 1, 1), null),
                enrollment("Group Life", "0", "1500", LocalDate.of(2027, 3, 20), null),
                enrollment("Old HMO", "2500", "9000", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 2, 28)),
                enrollment("Future plan", "1000", "1000", LocalDate.of(2027, 4, 1), null)));

        Contribution c = contributor.contribute(staff, march, basic, allowances);

        assertThat(c.lines()).containsExactly(new Line("HMO Gold", ComponentType.DEDUCTION, new BigDecimal("3000")));
        assertThat(c.employerBenefits()).isEqualByComparingTo("13500");
    }
}
