package com.uniservice.payroll.service;

import com.uniservice.auth.entity.User;
import com.uniservice.payroll.dto.PayrollDtos.*;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.*;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollServiceTest {

    @Mock private SalaryScaleRepository scales;
    @Mock private PayComponentRepository components;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private org.springframework.context.ApplicationEventPublisher events;

    private PayrollService service;
    private User finance;

    @BeforeEach
    void setUp() {
        service = new PayrollService(scales, components, runs, payslips, staffProfiles, List.of(), events);
        finance = new User();
        finance.setId(1L);
        finance.setUsername("fin");
        lenient().when(runs.save(any(PayrollRun.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(payslips.save(any(Payslip.class))).thenAnswer(i -> i.getArgument(0));
    }

    private StaffProfile staff(long id, String number, Integer level, Integer step, EmploymentStatus status) {
        User u = new User();
        u.setId(id + 100);
        u.setFirstName("S" + id);
        u.setLastName("Staff");
        StaffProfile p = StaffProfile.builder().user(u).staffNumber(number).gradeLevel(level).gradeStep(step)
                .employmentStatus(status).build();
        p.setId(id);
        return p;
    }

    private PayComponent component(String name, ComponentType type, CalcMode mode, String value) {
        return PayComponent.builder().name(name).componentType(type).calcMode(mode).value(new BigDecimal(value)).build();
    }

    @Test
    void generateComputesAllowancesDeductionsAndSkipsUngradedStaff() {
        when(runs.findByPeriod("2027-01")).thenReturn(Optional.empty());
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(
                component("Housing", ComponentType.ALLOWANCE, CalcMode.PERCENT_OF_BASIC, "20"),
                component("Transport", ComponentType.ALLOWANCE, CalcMode.FIXED, "5000"),
                component("Pension", ComponentType.DEDUCTION, CalcMode.PERCENT_OF_BASIC, "8")));
        when(staffProfiles.findAll()).thenReturn(List.of(
                staff(1, "S-1", 10, 2, EmploymentStatus.ACTIVE),
                staff(2, "S-2", null, null, EmploymentStatus.ACTIVE),
                staff(3, "S-3", 10, 2, EmploymentStatus.SEPARATED)));
        when(scales.findByGradeLevelAndGradeStep(10, 2)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(10).gradeStep(2).annualBasic(new BigDecimal("1200000.00")).build()));

        PayrollRunResponse run = service.generate(new GenerateRunRequest("2027-01"), finance);

        // basic 100000.00; allowances 20000 + 5000; deductions 8000
        assertThat(run.staffCount()).isEqualTo(1);
        assertThat(run.skippedCount()).isEqualTo(1);
        assertThat(run.totalGross()).isEqualByComparingTo("125000.00");
        assertThat(run.totalDeductions()).isEqualByComparingTo("8000.00");
        assertThat(run.totalNet()).isEqualByComparingTo("117000.00");
        assertThat(run.status()).isEqualTo(RunStatus.DRAFT);
    }

    @Test
    void generateAddsContributorLinesAndRecordsEmployerShare() {
        PayslipContributor pension = (staff, period, basic, allowances) -> new PayslipContributor.Contribution(
                List.of(new PayslipContributor.Line("Pension (8%)", ComponentType.DEDUCTION, basic.add(allowances).multiply(new BigDecimal("0.08")))),
                new BigDecimal("9600.00"), new BigDecimal("12000.00"), new BigDecimal("1500.00"));
        service = new PayrollService(scales, components, runs, payslips, staffProfiles, List.of(pension), events);
        when(runs.findByPeriod("2027-01")).thenReturn(Optional.empty());
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(
                component("Housing", ComponentType.ALLOWANCE, CalcMode.PERCENT_OF_BASIC, "20")));
        when(staffProfiles.findAll()).thenReturn(List.of(staff(1, "S-1", 10, 2, EmploymentStatus.ACTIVE)));
        when(scales.findByGradeLevelAndGradeStep(10, 2)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(10).gradeStep(2).annualBasic(new BigDecimal("1200000.00")).build()));

        PayrollRunResponse run = service.generate(new GenerateRunRequest("2027-01"), finance);

        // basic 100000 + housing 20000 = 120000 gross; pension 8% of 120000 = 9600
        assertThat(run.totalGross()).isEqualByComparingTo("120000.00");
        assertThat(run.totalDeductions()).isEqualByComparingTo("9600.00");
        assertThat(run.totalNet()).isEqualByComparingTo("110400.00");
        org.mockito.ArgumentCaptor<Payslip> slip = org.mockito.ArgumentCaptor.forClass(Payslip.class);
        verify(payslips).save(slip.capture());
        assertThat(slip.getValue().getLines()).extracting(PayslipLine::getName).contains("Pension (8%)");
        assertThat(slip.getValue().getPensionEmployer()).isEqualByComparingTo("12000.00");
        assertThat(slip.getValue().getBenefitsEmployer()).isEqualByComparingTo("1500.00");
    }

    @Test
    void generateRecalculatesDraftByClearingOldPayslips() {
        PayrollRun existing = PayrollRun.builder().period("2027-01").build();
        when(runs.findByPeriod("2027-01")).thenReturn(Optional.of(existing));
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
        when(staffProfiles.findAll()).thenReturn(List.of());

        service.generate(new GenerateRunRequest("2027-01"), finance);

        verify(payslips).deleteByRun(existing);
        verify(payslips).flush();
    }

    @Test
    void generateRefusesFinalizedRun() {
        PayrollRun existing = PayrollRun.builder().period("2027-01").status(RunStatus.FINALIZED).build();
        when(runs.findByPeriod("2027-01")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.generate(new GenerateRunRequest("2027-01"), finance))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("finalized");
        verify(payslips, never()).deleteByRun(any());
    }

    @Test
    void generateFailsWhenDeductionsExceedGross() {
        when(runs.findByPeriod("2027-01")).thenReturn(Optional.empty());
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of(
                component("Loan", ComponentType.DEDUCTION, CalcMode.FIXED, "999999")));
        when(staffProfiles.findAll()).thenReturn(List.of(staff(1, "S-1", 10, 2, EmploymentStatus.ACTIVE)));
        when(scales.findByGradeLevelAndGradeStep(10, 2)).thenReturn(Optional.of(
                SalaryScale.builder().annualBasic(new BigDecimal("1200000")).build()));

        assertThatThrownBy(() -> service.generate(new GenerateRunRequest("2027-01"), finance))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("S-1");
    }

    @Test
    void finalizeRequiresDraftWithPayslips() {
        PayrollRun empty = PayrollRun.builder().period("2027-01").build();
        when(runs.findById(1L)).thenReturn(Optional.of(empty));
        assertThatThrownBy(() -> service.finalizeRun(1L, finance)).isInstanceOf(IllegalArgumentException.class);

        PayrollRun ready = PayrollRun.builder().period("2027-02").staffCount(3).build();
        when(runs.findById(2L)).thenReturn(Optional.of(ready));
        PayrollRunResponse r = service.finalizeRun(2L, finance);
        assertThat(r.status()).isEqualTo(RunStatus.FINALIZED);
        assertThat(r.finalizedBy()).isEqualTo("fin");
        verify(events).publishEvent(new PayrollRunFinalizedEvent(null, "2027-02", "fin"));
        verify(events, times(1)).publishEvent(any(Object.class));

        assertThatThrownBy(() -> service.finalizeRun(2L, finance)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void staffCannotSeeOthersOrDraftPayslips() {
        StaffProfile owner = staff(1, "S-1", 10, 2, EmploymentStatus.ACTIVE);
        PayrollRun draft = PayrollRun.builder().period("2027-01").build();
        Payslip slip = Payslip.builder().run(draft).staffProfile(owner).basic(BigDecimal.TEN).gross(BigDecimal.TEN)
                .totalDeductions(BigDecimal.ZERO).net(BigDecimal.TEN).build();
        when(payslips.findById(9L)).thenReturn(Optional.of(slip));

        User other = new User();
        other.setId(55L);
        assertThatThrownBy(() -> service.getPayslip(9L, other, false)).isInstanceOf(AccessDeniedException.class);
        // owner, but run not finalized yet
        assertThatThrownBy(() -> service.getPayslip(9L, owner.getUser(), false)).isInstanceOf(AccessDeniedException.class);

        draft.setStatus(RunStatus.FINALIZED);
        assertThat(service.getPayslip(9L, owner.getUser(), false).net()).isEqualByComparingTo("10");
        // payroll managers can always read
        draft.setStatus(RunStatus.DRAFT);
        assertThat(service.getPayslip(9L, other, true)).isNotNull();
    }

    @Test
    void percentageAbove100Rejected() {
        assertThatThrownBy(() -> service.createComponent(
                new PayComponentRequest("Bad", ComponentType.ALLOWANCE, CalcMode.PERCENT_OF_BASIC, new BigDecimal("150"), true), finance))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void duplicateComponentNameRejected() {
        when(components.existsByNameIgnoreCase("Housing")).thenReturn(true);
        assertThatThrownBy(() -> service.createComponent(
                new PayComponentRequest("Housing", ComponentType.ALLOWANCE, CalcMode.FIXED, BigDecimal.ONE, true), finance))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already exists");
    }
}
