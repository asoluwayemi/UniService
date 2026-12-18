package com.uniservice.loans;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.loans.config.LoanProperties;
import com.uniservice.loans.dto.LoanDtos.*;
import com.uniservice.loans.entity.*;
import com.uniservice.loans.repository.LoanRepaymentRepository;
import com.uniservice.loans.repository.StaffLoanRepository;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.loans.service.LoanService;
import com.uniservice.loans.service.LoanService.PayrollLine;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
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
import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LoanServiceTest {

    @Mock private StaffLoanRepository loans;
    @Mock private LoanRepaymentRepository repayments;
    @Mock private StandingDeductionRepository deductions;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private SalaryScaleRepository scales;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;

    private LoanService service;
    private final List<StaffLoan> savedLoans = new ArrayList<>();
    private final List<LoanRepayment> savedRepayments = new ArrayList<>();
    private final List<StandingDeduction> savedDeductions = new ArrayList<>();
    private User staffUser;
    private User finance;
    private StaffProfile staff;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-18T09:00:00Z"), ZoneId.of("Africa/Lagos"));
        service = new LoanService(loans, repayments, deductions, staffProfiles, scales, runs, payslips, users,
                notifications, new LoanProperties(), clock);
        staffUser = User.builder().username("ada@uni.edu").firstName("Ada").lastName("Obi").build();
        staffUser.setId(5L);
        finance = User.builder().username("fin@uni.edu").build();
        finance.setId(9L);
        staff = StaffProfile.builder().user(staffUser).staffNumber("S-5").gradeLevel(10).gradeStep(2)
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        staff.setId(50L);

        // basic pay 100,000 a month; at most 33.33% (33,330.00) may go to repayments
        lenient().when(scales.findByGradeLevelAndGradeStep(10, 2)).thenReturn(Optional.of(
                SalaryScale.builder().gradeLevel(10).gradeStep(2).annualBasic(new BigDecimal("1200000.00")).build()));
        lenient().when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(staff));
        lenient().when(loans.save(any(StaffLoan.class))).thenAnswer(i -> {
            StaffLoan l = i.getArgument(0);
            if (l.getId() == null) { l.setId(100L + savedLoans.size()); savedLoans.add(l); }
            return l;
        });
        lenient().when(loans.findById(anyLong())).thenAnswer(i -> savedLoans.stream().filter(l -> l.getId().equals(i.getArgument(0))).findFirst());
        lenient().when(loans.findByStaffProfileAndStatus(any(), any())).thenAnswer(i ->
                savedLoans.stream().filter(l -> l.getStaffProfile() == i.getArgument(0) && l.getStatus() == i.getArgument(1)).toList());
        lenient().when(loans.existsByStaffProfileAndStatus(any(), any())).thenAnswer(i ->
                savedLoans.stream().anyMatch(l -> l.getStaffProfile() == i.getArgument(0) && l.getStatus() == i.getArgument(1)));
        lenient().when(repayments.save(any(LoanRepayment.class))).thenAnswer(i -> { savedRepayments.add(i.getArgument(0)); return i.getArgument(0); });
        lenient().when(repayments.totalRepaid(any())).thenAnswer(i -> savedRepayments.stream()
                .filter(r -> r.getLoan() == i.getArgument(0)).map(LoanRepayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        lenient().when(repayments.findByLoanOrderByPaidOnAscIdAsc(any())).thenAnswer(i ->
                savedRepayments.stream().filter(r -> r.getLoan() == i.getArgument(0)).toList());
        lenient().when(repayments.existsByLoanAndSourceAndPeriod(any(), any(), any())).thenAnswer(i -> savedRepayments.stream()
                .anyMatch(r -> r.getLoan() == i.getArgument(0) && r.getSource() == i.getArgument(1) && i.getArgument(2).equals(r.getPeriod())));
        lenient().when(deductions.findByStaffProfileOrderByStartPeriodDesc(any())).thenAnswer(i ->
                savedDeductions.stream().filter(d -> d.getStaffProfile() == i.getArgument(0)).toList());
        lenient().when(runs.findByPeriod(anyString())).thenReturn(Optional.empty());
    }

    private StaffLoan activeLoan(LoanKind kind, String total, int months, String start) {
        StaffLoan l = StaffLoan.builder().staffProfile(staff).kind(kind).status(LoanStatus.ACTIVE)
                .principal(new BigDecimal(total)).totalRepayable(new BigDecimal(total)).months(months)
                .installment(new BigDecimal(total).divide(BigDecimal.valueOf(months), 2, java.math.RoundingMode.UP))
                .startPeriod(start).build();
        return loans.save(l);
    }

    private StaffLoan request(LoanKind kind, String amount, int months) {
        return loans.findById(service.apply(new ApplyRequest(kind, new BigDecimal(amount), months, "School fees"), staffUser).id()).orElseThrow();
    }

    // ---- applying ----

    @Test
    void apply_recordsTheRequest_andTellsFinance() {
        User officer = new User();
        when(users.findByRoles_NameAndEnabledTrue("FINANCE_OFFICER")).thenReturn(List.of(officer));

        LoanResponse r = service.apply(new ApplyRequest(LoanKind.COOPERATIVE, new BigDecimal("300000"), 12, " School fees "), staffUser);

        assertThat(r.status()).isEqualTo(LoanStatus.REQUESTED);
        assertThat(r.installment()).isEqualByComparingTo("25000.00");
        assertThat(r.purpose()).isEqualTo("School fees");
        verify(notifications).notify(eq(officer), contains("Ada Obi asked for a cooperative loan of \u20A6300,000.00 over 12 months"), eq("/loans"));
    }

    @Test
    void apply_refusesRepaymentsAboveAThirdOfBasicPay_countingWhatIsAlreadyCommitted() {
        activeLoan(LoanKind.CAR, "240000", 12, "2026-06");   // 20,000 a month already
        savedDeductions.add(StandingDeduction.builder().staffProfile(staff).name("Union dues").monthlyAmount(new BigDecimal("3330"))
                .startPeriod("2026-01").build());             // 3,330 more: 10,000 left of 33,330

        assertThatThrownBy(() -> request(LoanKind.PERSONAL, "120000", 10))
                .hasMessageContaining("\u20A612,000.00 a month is more than the \u20A610,000.00 you can still commit");
        assertThat(request(LoanKind.PERSONAL, "100000", 10).getInstallment()).isEqualByComparingTo("10000.00");
    }

    @Test
    void apply_enforcesTheSalaryAdvanceAndLoanLimits() {
        assertThatThrownBy(() -> request(LoanKind.SALARY_ADVANCE, "50000", 4)).hasMessageContaining("within 3 months");
        assertThatThrownBy(() -> request(LoanKind.SALARY_ADVANCE, "100000.01", 3)).hasMessageContaining("at most \u20A6100,000.00");
        assertThatThrownBy(() -> request(LoanKind.HOUSING, "1200000.01", 60)).hasMessageContaining("at most \u20A61,200,000.00");
        assertThatThrownBy(() -> request(LoanKind.HOUSING, "600000", 61)).hasMessageContaining("within 60 months");

        activeLoan(LoanKind.SALARY_ADVANCE, "30000", 3, "2026-11");
        assertThatThrownBy(() -> request(LoanKind.SALARY_ADVANCE, "30000", 3)).hasMessageContaining("Only one can run at a time");
    }

    @Test
    void apply_needsASalaryScale_andAllowsOneOpenRequest() {
        staff.setGradeStep(9);
        assertThatThrownBy(() -> request(LoanKind.PERSONAL, "10000", 2)).hasMessageContaining("no salary scale");

        staff.setGradeStep(2);
        request(LoanKind.PERSONAL, "10000", 2);
        assertThatThrownBy(() -> request(LoanKind.CAR, "10000", 2)).hasMessageContaining("already have a request waiting");
    }

    @Test
    void cancel_onlyTheOwnersOwnOpenRequest() {
        StaffLoan loan = request(LoanKind.PERSONAL, "10000", 2);
        assertThatThrownBy(() -> service.cancel(loan.getId(), finance)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.cancel(loan.getId(), staffUser).status()).isEqualTo(LoanStatus.CANCELLED);
        assertThatThrownBy(() -> service.cancel(loan.getId(), staffUser)).hasMessageContaining("waiting for a decision");
    }

    // ---- deciding ----

    @Test
    void approve_setsInterestScheduleAndStart_andTellsTheStaffMember() {
        StaffLoan loan = request(LoanKind.CAR, "300000", 12);

        LoanResponse r = service.approve(loan.getId(), new ApproveRequest("2027-01", new BigDecimal("10"), null, "Approved by committee"), finance);

        assertThat(r.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(r.totalRepayable()).isEqualByComparingTo("330000.00");
        assertThat(r.installment()).isEqualByComparingTo("27500.00");
        assertThat(r.startPeriod()).isEqualTo("2027-01");
        assertThat(r.endPeriod()).isEqualTo("2027-12");
        assertThat(r.decidedBy()).isEqualTo("fin@uni.edu");
        verify(notifications).notify(eq(staffUser), contains("\u20A627,500.00 a month will be deducted from your pay from January 2027"), eq("/my-loans"));
    }

    @Test
    void approve_refusesPastOrFinalizedMonths_ownLoans_andUnaffordableTerms() {
        StaffLoan loan = request(LoanKind.CAR, "300000", 12);
        assertThatThrownBy(() -> service.approve(loan.getId(), new ApproveRequest("2026-11", BigDecimal.ZERO, null, null), finance))
                .hasMessageContaining("month that has passed");
        when(runs.findByPeriod("2026-12")).thenReturn(Optional.of(PayrollRun.builder().period("2026-12").status(RunStatus.FINALIZED).build()));
        assertThatThrownBy(() -> service.approve(loan.getId(), new ApproveRequest("2026-12", BigDecimal.ZERO, null, null), finance))
                .hasMessageContaining("already finalized");
        assertThatThrownBy(() -> service.approve(loan.getId(), new ApproveRequest("2027-01", BigDecimal.ZERO, null, null), staffUser))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.approve(loan.getId(), new ApproveRequest("2027-01", BigDecimal.ZERO, 6, null), finance))
                .hasMessageContaining("\u20A650,000.00 is more than the \u20A633,330.00");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.REQUESTED);
    }

    @Test
    void reject_recordsTheReason() {
        StaffLoan loan = request(LoanKind.PERSONAL, "10000", 2);
        LoanResponse r = service.reject(loan.getId(), new RejectRequest(" Too many loans "), finance);
        assertThat(r.status()).isEqualTo(LoanStatus.REJECTED);
        assertThat(r.decisionComment()).isEqualTo("Too many loans");
        assertThatThrownBy(() -> service.reject(loan.getId(), new RejectRequest("again"), finance)).hasMessageContaining("already been decided");
    }

    // ---- payroll ----

    @Test
    void payrollLines_includeStartedLoans_capTheLastInstallment_andCurrentDeductions() {
        StaffLoan car = activeLoan(LoanKind.CAR, "100000", 3, "2026-11");      // 33,333.34 a month
        activeLoan(LoanKind.PERSONAL, "20000", 2, "2027-02");                   // not started yet
        savedRepayments.add(LoanRepayment.builder().loan(car).amount(new BigDecimal("66666.68")).source(RepaymentSource.PAYROLL).period("2026-12").build());
        StandingDeduction dues = StandingDeduction.builder().staffProfile(staff).name("Union dues").monthlyAmount(new BigDecimal("1500"))
                .startPeriod("2026-06").endPeriod("2027-01").build();
        dues.setId(7L);
        savedDeductions.add(dues);

        List<PayrollLine> lines = service.payrollLines(staff, YearMonth.of(2027, 1));

        assertThat(lines).containsExactly(
                new PayrollLine("Car loan #" + car.getId(), new BigDecimal("33333.32"), "LOAN:" + car.getId()),
                new PayrollLine("Union dues", new BigDecimal("1500"), "DED:7"));
        assertThat(service.payrollLines(staff, YearMonth.of(2027, 2))).extracting(PayrollLine::name)
                .containsExactly("Car loan #" + car.getId(), "Personal loan #" + (car.getId() + 1));   // January is not recorded until finalized
    }

    @Test
    void finalizingPayroll_recordsEachLoanOnce_andClosesRepaidLoans() {
        StaffLoan car = activeLoan(LoanKind.CAR, "50000", 2, "2026-12");
        savedRepayments.add(LoanRepayment.builder().loan(car).amount(new BigDecimal("25000")).source(RepaymentSource.PAYROLL).period("2026-11").build());
        PayrollRun run = PayrollRun.builder().period("2027-01").status(RunStatus.FINALIZED).build();
        run.setId(3L);
        Payslip slip = Payslip.builder().run(run).staffProfile(staff).lines(new ArrayList<>()).build();
        slip.getLines().add(PayslipLine.builder().name("Housing").componentType(ComponentType.ALLOWANCE).amount(new BigDecimal("9000")).build());
        slip.getLines().add(PayslipLine.builder().name("Car loan").componentType(ComponentType.DEDUCTION).amount(new BigDecimal("25000.00")).reference("LOAN:" + car.getId()).build());
        slip.getLines().add(PayslipLine.builder().name("Union dues").componentType(ComponentType.DEDUCTION).amount(new BigDecimal("1500")).reference("DED:7").build());
        when(runs.findById(3L)).thenReturn(Optional.of(run));
        when(payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)).thenReturn(List.of(slip));

        service.onPayrollFinalized(new PayrollRunFinalizedEvent(3L, "2027-01", "fin@uni.edu"));
        service.onPayrollFinalized(new PayrollRunFinalizedEvent(3L, "2027-01", "fin@uni.edu"));

        assertThat(savedRepayments).hasSize(2);
        LoanRepayment recorded = savedRepayments.get(1);
        assertThat(recorded.getAmount()).isEqualByComparingTo("25000");
        assertThat(recorded.getPeriod()).isEqualTo("2027-01");
        assertThat(recorded.getPaidOn()).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(car.getStatus()).isEqualTo(LoanStatus.COMPLETED);
        verify(notifications).notify(eq(staffUser), contains("fully repaid"), eq("/my-loans"));
    }

    @Test
    void recordPayment_cannotExceedTheBalance_andClosesTheLoan() {
        StaffLoan car = activeLoan(LoanKind.CAR, "50000", 2, "2026-12");
        assertThatThrownBy(() -> service.recordPayment(car.getId(), new PaymentRequest(new BigDecimal("50000.01"), LocalDate.of(2026, 12, 18), null), finance))
                .hasMessageContaining("Only \u20A650,000.00 is outstanding");
        assertThatThrownBy(() -> service.recordPayment(car.getId(), new PaymentRequest(BigDecimal.TEN, LocalDate.of(2026, 12, 19), null), finance))
                .hasMessageContaining("future");

        LoanResponse r = service.recordPayment(car.getId(), new PaymentRequest(new BigDecimal("50000"), LocalDate.of(2026, 12, 18), "Paid off early"), finance);
        assertThat(r.status()).isEqualTo(LoanStatus.COMPLETED);
        assertThat(r.outstanding()).isEqualByComparingTo("0");
        assertThat(r.repayments()).singleElement().satisfies(p -> assertThat(p.source()).isEqualTo(RepaymentSource.MANUAL));
    }

    @Test
    void stoppingADeduction_cannotReachBackIntoFinalizedPayroll() {
        StandingDeduction dues = StandingDeduction.builder().staffProfile(staff).name("Union dues").monthlyAmount(new BigDecimal("1500"))
                .startPeriod("2026-06").build();
        dues.setId(7L);
        when(deductions.findById(7L)).thenReturn(Optional.of(dues));
        when(deductions.save(any(StandingDeduction.class))).thenAnswer(i -> i.getArgument(0));
        when(runs.findAllByOrderByPeriodDesc()).thenReturn(List.of(
                PayrollRun.builder().period("2026-12").status(RunStatus.DRAFT).build(),
                PayrollRun.builder().period("2026-11").status(RunStatus.FINALIZED).build()));

        assertThatThrownBy(() -> service.stopDeduction(7L, new StopRequest("2026-10"), finance)).hasMessageContaining("up to 2026-11 is finalized");
        DeductionResponse r = service.stopDeduction(7L, new StopRequest("2026-11"), finance);
        assertThat(r.endPeriod()).isEqualTo("2026-11");
        assertThat(r.current()).isFalse();
    }
}
