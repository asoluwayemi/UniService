package com.uniservice.unions;

import com.uniservice.auth.entity.User;
import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.payroll.dto.PayrollDtos.GenerateRunRequest;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.PayComponentRepository;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.payroll.service.PayrollService;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.unions.entity.*;
import com.uniservice.unions.repository.UnionDuesDeductionRepository;
import com.uniservice.unions.repository.UnionDuesRateRepository;
import com.uniservice.unions.repository.UnionMembershipRepository;
import com.uniservice.unions.service.UnionDuesPayrollService;
import com.uniservice.unions.service.UnionDuesPayslipContributor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UnionDuesPayrollServiceTest {

    @Mock private UnionMembershipRepository memberships;
    @Mock private UnionDuesRateRepository rates;
    @Mock private UnionDuesDeductionRepository deductions;
    @Mock private StandingDeductionRepository standingDeductions;
    @Mock private PayComponentRepository components;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;

    private final YearMonth march = YearMonth.of(2027, 3);
    private UnionDuesPayrollService dues;
    private UnionDuesPayslipContributor contributor;
    private StaffUnion asuu;
    private StaffProfile ada;
    private UnionMembership membership;

    @BeforeEach
    void setUp() {
        dues = new UnionDuesPayrollService(memberships, rates, deductions, standingDeductions, components, runs, payslips);
        contributor = new UnionDuesPayslipContributor(dues);
        asuu = StaffUnion.builder().code("ASUU").name("Academic Staff Union of Universities")
                .coveredCategories(EnumSet.of(StaffCategory.ACADEMIC)).build();
        asuu.setId(1L);
        User u = User.builder().firstName("Ada").lastName("Obi").build();
        u.setId(100L);
        ada = StaffProfile.builder().staffNumber("UI/1").user(u).category(StaffCategory.ACADEMIC).gradeLevel(8).gradeStep(3).build();
        ada.setId(10L);
        membership = UnionMembership.builder().union(asuu).staffProfile(ada).joinDate(LocalDate.of(2027, 1, 15)).build();
        membership.setId(5L);
        when(memberships.findByStaffProfileOrderByJoinDateDescIdDesc(ada)).thenReturn(List.of(membership));
        when(memberships.findById(5L)).thenReturn(Optional.of(membership));
        when(rates.findByUnionOrderByEffectiveFromDesc(asuu)).thenReturn(List.of(
                rate(CalcMode.FIXED, "2500", "2027-06"),
                rate(CalcMode.PERCENT_OF_BASIC, "1", "2026-01")));
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
    }

    private UnionDuesRate rate(CalcMode mode, String value, String from) {
        return UnionDuesRate.builder().union(asuu).calcMode(mode).rate(new BigDecimal(value)).effectiveFrom(from).build();
    }

    private List<PayslipContributor.Line> lines(YearMonth period, String basic) {
        return contributor.contribute(ada, period, new BigDecimal(basic), BigDecimal.ZERO).lines();
    }

    @Test
    void percentageDuesAreWorkedOutOnMonthlyBasicAndRounded() {
        assertThat(UnionDuesPayrollService.dues(rate(CalcMode.PERCENT_OF_BASIC, "1.5", "2027-01"), new BigDecimal("123456.78")))
                .isEqualByComparingTo("1851.85");
        assertThat(UnionDuesPayrollService.dues(rate(CalcMode.FIXED, "2500", "2027-01"), new BigDecimal("999999")))
                .isEqualByComparingTo("2500.00");
        assertThat(UnionDuesPayrollService.describe(rate(CalcMode.PERCENT_OF_BASIC, "1.5000", "2027-01"))).isEqualTo("1.5% of basic");
    }

    @Test
    void eachPayrollMonthUsesTheRateInEffectThen() {
        assertThat(lines(march, "100000")).singleElement().satisfies(l -> {
            assertThat(l.name()).isEqualTo("Union dues – ASUU");
            assertThat(l.type()).isEqualTo(ComponentType.DEDUCTION);
            assertThat(l.amount()).isEqualByComparingTo("1000.00");
            assertThat(l.reference()).isEqualTo("UNION_DUES:5");
        });
        assertThat(lines(YearMonth.of(2027, 6), "100000")).singleElement()
                .satisfies(l -> assertThat(l.amount()).isEqualByComparingTo("2500.00"));
    }

    @Test
    void duesRunFromTheJoinMonthUntilTheMemberLeaves() {
        assertThat(lines(YearMonth.of(2026, 12), "100000")).isEmpty();
        assertThat(lines(YearMonth.of(2027, 1), "100000")).hasSize(1);

        membership.setExitDate(LocalDate.of(2027, 3, 31));
        assertThat(lines(march, "100000")).hasSize(1);
        membership.setExitDate(LocalDate.of(2027, 3, 20));
        assertThat(lines(march, "100000")).isEmpty();
        assertThat(lines(YearMonth.of(2027, 2), "100000")).hasSize(1);
    }

    @Test
    void noDuesForLeaversOrAMonthAlreadyRecorded() {
        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThat(lines(march, "100000")).isEmpty();

        ada.setEmploymentStatus(EmploymentStatus.ACTIVE);
        when(deductions.existsByMembershipAndPeriod(membership, "2027-03")).thenReturn(true);
        assertThat(lines(march, "100000")).isEmpty();
    }

    @Test
    void aManualUnionDeductionStopsTheAutomaticOneSoNobodyPaysTwice() {
        StandingDeduction manual = StandingDeduction.builder().staffProfile(ada).name("ASUU check-off")
                .monthlyAmount(new BigDecimal("1200")).startPeriod("2026-06").build();
        when(standingDeductions.findByStaffProfileOrderByStartPeriodDesc(ada)).thenReturn(List.of(manual));

        assertThat(lines(march, "100000")).isEmpty();
        assertThat(dues.manualDeduction(ada, asuu, march)).contains("standing deduction \"ASUU check-off\"");

        manual.setEndPeriod("2027-02");
        assertThat(lines(march, "100000")).hasSize(1);

        manual.setEndPeriod(null);
        manual.setName("Staff cooperative savings");
        assertThat(lines(march, "100000")).hasSize(1);
    }

    @Test
    void aGlobalUnionPayComponentAlsoCountsAsManual() {
        PayComponent c = PayComponent.builder().name("Union dues").componentType(ComponentType.DEDUCTION)
                .calcMode(CalcMode.FIXED).value(new BigDecimal("500")).build();
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(c));

        assertThat(lines(march, "100000")).isEmpty();
    }

    @Test
    void payrollRunDeductsDuesAndFinalizingRecordsThemOnce() {
        SalaryScaleRepository scales = mock(SalaryScaleRepository.class);
        StaffProfileRepository staff = mock(StaffProfileRepository.class);
        PayrollService payroll = new PayrollService(scales, components, runs, payslips, staff, List.of(contributor),
                mock(org.springframework.context.ApplicationEventPublisher.class));
        when(runs.findByPeriod(anyString())).thenReturn(Optional.empty());
        when(runs.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        List<Payslip> slips = new ArrayList<>();
        when(payslips.save(any(Payslip.class))).thenAnswer(inv -> { slips.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(scales.findByGradeLevelAndGradeStep(8, 3)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(8).gradeStep(3).annualBasic(new BigDecimal("1200000")).build()));
        when(staff.findAll()).thenReturn(List.of(ada));

        payroll.generate(new GenerateRunRequest("2027-03"), User.builder().username("payroll").build());

        assertThat(slips).singleElement().satisfies(s -> {
            assertThat(s.getLines()).extracting(PayslipLine::getName).containsExactly("Union dues – ASUU");
            assertThat(s.getTotalDeductions()).isEqualByComparingTo("1000");
            assertThat(s.getNet()).isEqualByComparingTo("99000");
        });

        PayrollRun run = PayrollRun.builder().period("2027-03").status(RunStatus.FINALIZED).build();
        run.setId(9L);
        when(runs.findById(9L)).thenReturn(Optional.of(run));
        Payslip slip = slips.get(0);
        slip.getLines().add(slip.getLines().get(0)); // the same reference twice must not record twice
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)).thenReturn(List.of(slip));

        dues.onPayrollFinalized(new PayrollRunFinalizedEvent(9L, "2027-03", "payroll"));

        ArgumentCaptor<UnionDuesDeduction> saved = ArgumentCaptor.forClass(UnionDuesDeduction.class);
        verify(deductions, times(1)).save(saved.capture());
        assertThat(saved.getValue().getAmount()).isEqualByComparingTo("1000");
        assertThat(saved.getValue().getPeriod()).isEqualTo("2027-03");
        assertThat(saved.getValue().getUnion()).isSameAs(asuu);
        assertThat(saved.getValue().getBasic()).isEqualByComparingTo("100000");
        assertThat(saved.getValue().getRateDescription()).isEqualTo("1% of basic");
        assertThat(saved.getValue().getPayrollRunId()).isEqualTo(9L);
    }
}
