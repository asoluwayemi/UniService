package com.uniservice.cooperative;

import com.uniservice.auth.entity.User;
import com.uniservice.cooperative.entity.*;
import com.uniservice.cooperative.repository.*;
import com.uniservice.cooperative.service.CooperativePayrollService;
import com.uniservice.cooperative.service.CooperativePayslipContributor;
import com.uniservice.loans.entity.RepaymentSource;
import com.uniservice.notification.service.NotificationService;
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
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CooperativePayrollServiceTest {

    @Mock private CooperativeMembershipRepository memberships;
    @Mock private CooperativeRequestRepository requests;
    @Mock private LedgerEntryRepository ledger;
    @Mock private CooperativeLoanRepository loans;
    @Mock private CoopLoanRepaymentRepository repayments;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private NotificationService notifications;

    private final Clock clock = Clock.fixed(Instant.parse("2027-03-10T09:00:00Z"), ZoneOffset.UTC);
    private final YearMonth march = YearMonth.of(2027, 3);
    private CooperativePayrollService coop;
    private CooperativePayslipContributor contributor;
    private CooperativeSociety society;
    private StaffProfile ada;
    private CooperativeMembership membership;

    @BeforeEach
    void setUp() {
        coop = new CooperativePayrollService(memberships, requests, ledger, loans, repayments, runs, payslips, notifications, clock);
        contributor = new CooperativePayslipContributor(coop);
        society = CooperativeSociety.builder().name("Staff Thrift").monthlyMinimum(new BigDecimal("5000"))
                .entranceFee(new BigDecimal("2000.00")).build();
        society.setId(1L);
        User u = User.builder().firstName("Ada").lastName("Obi").build();
        u.setId(100L);
        ada = StaffProfile.builder().staffNumber("UI/1").user(u).gradeLevel(8).gradeStep(3).build();
        ada.setId(10L);
        membership = CooperativeMembership.builder().society(society).staffProfile(ada).monthlyAmount(new BigDecimal("10000.00"))
                .status(MembershipStatus.ACTIVE).appliedOn(LocalDate.of(2027, 1, 5)).startPeriod("2027-02").build();
        membership.setId(5L);
        when(memberships.findByStaffProfileAndStatus(ada, MembershipStatus.ACTIVE)).thenReturn(List.of(membership));
        when(memberships.findById(5L)).thenReturn(Optional.of(membership));
    }

    private List<PayslipContributor.Line> lines(YearMonth period) {
        return contributor.contribute(ada, period, new BigDecimal("100000"), BigDecimal.ZERO).lines();
    }

    @Test
    void firstMonthDeductsSavingsAndTheEntranceFee() {
        List<PayslipContributor.Line> out = lines(march);

        assertThat(out).extracting(PayslipContributor.Line::name)
                .containsExactly("Cooperative entrance fee – Staff Thrift", "Cooperative savings – Staff Thrift");
        assertThat(out).extracting(PayslipContributor.Line::reference).containsExactly("COOP_FEE:5", "COOP_SAV:5");
        assertThat(out).allMatch(l -> l.type() == ComponentType.DEDUCTION);
        assertThat(out.get(0).amount()).isEqualByComparingTo("2000");
        assertThat(out.get(1).amount()).isEqualByComparingTo("10000");
    }

    @Test
    void theEntranceFeeIsTakenOnlyOnce() {
        when(ledger.existsByMembershipAndEntryType(membership, EntryType.ENTRANCE_FEE)).thenReturn(true);
        assertThat(lines(march)).extracting(PayslipContributor.Line::reference).containsExactly("COOP_SAV:5");
    }

    @Test
    void aMonthAlreadyRecordedIsNeverDeductedTwice() {
        when(ledger.existsByMembershipAndEntryType(membership, EntryType.ENTRANCE_FEE)).thenReturn(true);
        when(ledger.existsByMembershipAndEntryTypeAndPeriod(membership, EntryType.SAVINGS, "2027-03")).thenReturn(true);
        assertThat(lines(march)).isEmpty();
        assertThat(lines(YearMonth.of(2027, 4))).hasSize(1);
    }

    @Test
    void nothingBeforeTheStartMonthAndNothingForLeavers() {
        assertThat(lines(YearMonth.of(2027, 1))).isEmpty();
        clearInvocations(memberships);
        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThat(contributor.contribute(ada, march, BigDecimal.TEN, BigDecimal.ZERO)).isEqualTo(PayslipContributor.Contribution.none());
        verifyNoInteractions(memberships);
    }

    @Test
    void anApprovedChangeAppliesFromItsEffectiveMonth() {
        CooperativeRequest change = CooperativeRequest.builder().membership(membership).kind(RequestKind.CHANGE_AMOUNT)
                .amount(new BigDecimal("15000.00")).status(RequestStatus.APPROVED).effectivePeriod("2027-04").build();
        change.setId(9L);
        when(requests.findByMembershipAndKindAndStatus(membership, RequestKind.CHANGE_AMOUNT, RequestStatus.APPROVED)).thenReturn(List.of(change));

        assertThat(coop.monthlyAmountFor(membership, march)).isEqualByComparingTo("10000");
        assertThat(coop.monthlyAmountFor(membership, YearMonth.of(2027, 4))).isEqualByComparingTo("15000");
        assertThat(coop.monthlyAmountFor(membership, YearMonth.of(2027, 9))).isEqualByComparingTo("15000");
    }

    @Test
    void loanRepaymentsAreTheirOwnLineAndTheLastOneIsSmaller() {
        when(ledger.existsByMembershipAndEntryType(membership, EntryType.ENTRANCE_FEE)).thenReturn(true);
        CooperativeLoan loan = loan(new BigDecimal("25000.00"), new BigDecimal("10000.00"), "2027-02");
        when(loans.findByMembershipAndStatusIn(eq(membership), anyCollection())).thenReturn(List.of(loan));
        when(repayments.findByLoanOrderByPaidOnAscIdAsc(loan)).thenReturn(List.of(
                repayment(loan, "10000.00", "2027-01"), repayment(loan, "10000.00", "2027-02")));

        List<PayslipContributor.Line> out = lines(march);

        assertThat(out).extracting(PayslipContributor.Line::reference).containsExactly("COOP_SAV:5", "COOP_LOAN:7");
        assertThat(out.get(1).name()).isEqualTo("Cooperative loan #7 – Staff Thrift");
        assertThat(out.get(1).amount()).isEqualByComparingTo("5000");

        when(repayments.existsByLoanAndPeriod(loan, "2027-03")).thenReturn(true);
        assertThat(lines(march)).extracting(PayslipContributor.Line::reference).containsExactly("COOP_SAV:5");
    }

    @Test
    void finalizingRecordsSavingsFeeAndRepaymentOnceAndClosesARepaidLoan() {
        CooperativeLoan loan = loan(new BigDecimal("20000.00"), new BigDecimal("10000.00"), "2027-02");
        when(loans.findById(7L)).thenReturn(Optional.of(loan));
        List<CoopLoanRepayment> paid = new ArrayList<>(List.of(repayment(loan, "10000.00", "2027-02")));
        when(repayments.findByLoanOrderByPaidOnAscIdAsc(loan)).thenAnswer(inv -> List.copyOf(paid));
        when(repayments.save(any(CoopLoanRepayment.class))).thenAnswer(inv -> { paid.add(inv.getArgument(0)); return inv.getArgument(0); });
        PayrollRun run = PayrollRun.builder().period("2027-03").build();
        run.setId(1L);
        Payslip slip = Payslip.builder().run(run).staffProfile(ada).lines(new ArrayList<>()).build();
        slip.getLines().add(line(slip, "10000.00", "COOP_SAV:5"));
        slip.getLines().add(line(slip, "10000.00", "COOP_SAV:5")); // a stray duplicate is ignored
        slip.getLines().add(line(slip, "2000.00", "COOP_FEE:5"));
        slip.getLines().add(line(slip, "10000.00", "COOP_LOAN:7"));
        slip.getLines().add(line(slip, "500.00", "LOAN:3"));
        when(runs.findById(1L)).thenReturn(Optional.of(run));
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)).thenReturn(List.of(slip));

        coop.onPayrollFinalized(new PayrollRunFinalizedEvent(1L, "2027-03", "payroll"));

        ArgumentCaptor<LedgerEntry> saved = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledger, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(LedgerEntry::getEntryType).containsExactly(EntryType.SAVINGS, EntryType.ENTRANCE_FEE);
        assertThat(saved.getAllValues()).allMatch(e -> e.getPeriod().equals("2027-03") && e.getPayrollRunId() == 1L
                && e.getEntryDate().equals(LocalDate.of(2027, 3, 31)));
        verify(repayments, times(1)).save(any());
        assertThat(paid.get(1).getSource()).isEqualTo(RepaymentSource.PAYROLL);
        assertThat(loan.getStatus()).isEqualTo(CoopLoanStatus.COMPLETED);
        verify(notifications).notify(eq(ada.getUser()), contains("fully repaid"), eq("/my-cooperative"));

        // the same event again records nothing more
        when(ledger.existsByMembershipAndEntryTypeAndPeriod(membership, EntryType.SAVINGS, "2027-03")).thenReturn(true);
        when(ledger.existsByMembershipAndEntryType(membership, EntryType.ENTRANCE_FEE)).thenReturn(true);
        when(repayments.existsByLoanAndPeriod(loan, "2027-03")).thenReturn(true);
        coop.onPayrollFinalized(new PayrollRunFinalizedEvent(1L, "2027-03", "payroll"));
        verify(ledger, times(2)).save(any());
        verify(repayments, times(1)).save(any());
    }

    @Test
    void payrollDeductsMembersButNotStaffOnSalaryHoldOrWhoHaveLeft() {
        StaffProfile held = StaffProfile.builder().staffNumber("UI/2").gradeLevel(8).gradeStep(3).build();
        held.setId(11L);
        StaffProfile left = StaffProfile.builder().staffNumber("UI/3").gradeLevel(8).gradeStep(3)
                .employmentStatus(EmploymentStatus.SEPARATED).build();
        left.setId(12L);
        CooperativeMembership heldMembership = CooperativeMembership.builder().society(society).staffProfile(held)
                .monthlyAmount(new BigDecimal("8000")).status(MembershipStatus.ACTIVE).startPeriod("2027-01").build();
        heldMembership.setId(6L);
        when(memberships.findByStaffProfileAndStatus(held, MembershipStatus.ACTIVE)).thenReturn(List.of(heldMembership));
        when(ledger.existsByMembershipAndEntryType(any(), eq(EntryType.ENTRANCE_FEE))).thenReturn(true);

        SalaryScaleRepository scales = mock(SalaryScaleRepository.class);
        PayComponentRepository components = mock(PayComponentRepository.class);
        StaffProfileRepository staff = mock(StaffProfileRepository.class);
        PayrollService payroll = new PayrollService(scales, components, runs, payslips, staff, List.of(contributor),
                mock(org.springframework.context.ApplicationEventPublisher.class));
        payroll.setHolds(List.of(p -> p == held ? Optional.of("Salary held pending verification") : Optional.empty()));
        when(runs.findByPeriod(anyString())).thenReturn(Optional.empty());
        when(runs.save(any(PayrollRun.class))).thenAnswer(inv -> inv.getArgument(0));
        List<Payslip> slips = new ArrayList<>();
        when(payslips.save(any(Payslip.class))).thenAnswer(inv -> { slips.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(components.findByActiveTrueOrderByIdAsc()).thenReturn(List.of());
        when(scales.findByGradeLevelAndGradeStep(8, 3)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(8).gradeStep(3).annualBasic(new BigDecimal("1200000")).build()));
        when(staff.findAll()).thenReturn(List.of(ada, held, left));

        var run = payroll.generate(new GenerateRunRequest("2027-03"), User.builder().username("payroll").build());

        assertThat(run.heldCount()).isEqualTo(1);
        assertThat(slips).singleElement().satisfies(s -> {
            assertThat(s.getStaffProfile()).isSameAs(ada);
            assertThat(s.getLines()).extracting(PayslipLine::getName).containsExactly("Cooperative savings – Staff Thrift");
            assertThat(s.getTotalDeductions()).isEqualByComparingTo("10000");
        });
        verify(memberships, never()).findByStaffProfileAndStatus(held, MembershipStatus.ACTIVE);
        verify(memberships, never()).findByStaffProfileAndStatus(left, MembershipStatus.ACTIVE);
    }

    private CooperativeLoan loan(BigDecimal total, BigDecimal installment, String start) {
        CooperativeLoan l = CooperativeLoan.builder().membership(membership).principal(total).totalRepayable(total)
                .months(3).installment(installment).startPeriod(start).purpose("School fees").status(CoopLoanStatus.ACTIVE).build();
        l.setId(7L);
        return l;
    }

    private static CoopLoanRepayment repayment(CooperativeLoan loan, String amount, String period) {
        return CoopLoanRepayment.builder().loan(loan).amount(new BigDecimal(amount)).source(RepaymentSource.PAYROLL)
                .period(period).paidOn(YearMonth.parse(period).atEndOfMonth()).build();
    }

    private static PayslipLine line(Payslip slip, String amount, String ref) {
        return PayslipLine.builder().payslip(slip).name("x").componentType(ComponentType.DEDUCTION)
                .amount(new BigDecimal(amount)).reference(ref).build();
    }
}
