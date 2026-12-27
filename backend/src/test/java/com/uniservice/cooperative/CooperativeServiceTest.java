package com.uniservice.cooperative;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.cooperative.dto.CooperativeDtos.*;
import com.uniservice.cooperative.entity.*;
import com.uniservice.cooperative.repository.*;
import com.uniservice.cooperative.service.CooperativePayrollService;
import com.uniservice.cooperative.service.CooperativeService;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.loans.entity.RepaymentSource;
import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CooperativeServiceTest {

    @Mock private CooperativeSocietyRepository societies;
    @Mock private CooperativeMembershipRepository memberships;
    @Mock private CooperativeRequestRepository requests;
    @Mock private LedgerEntryRepository ledger;
    @Mock private CooperativeLoanRepository loans;
    @Mock private LoanGuarantorRepository guarantors;
    @Mock private CoopLoanRepaymentRepository repayments;
    @Mock private StandingDeductionRepository standingDeductions;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;
    @Mock private PayrollRunRepository runs;
    @Mock private PayslipRepository payslips;

    private final Clock clock = Clock.fixed(Instant.parse("2027-03-10T09:00:00Z"), ZoneOffset.UTC);
    private CooperativeService service;
    private CooperativeSociety society;
    private User adaUser, bolaUser, chidiUser, officer;
    private StaffProfile ada, bola, chidi;
    private CooperativeMembership adaM, bolaM, chidiM;
    private final Map<CooperativeMembership, List<LedgerEntry>> books = new HashMap<>();
    private final List<LoanGuarantor> savedGuarantors = new ArrayList<>();

    @BeforeEach
    void setUp() {
        CooperativePayrollService payroll = new CooperativePayrollService(memberships, requests, ledger, loans, repayments,
                runs, payslips, notifications, clock);
        service = new CooperativeService(societies, memberships, requests, ledger, loans, guarantors, repayments,
                standingDeductions, staffProfiles, users, notifications, payroll, clock);
        society = CooperativeSociety.builder().name("Staff Thrift").monthlyMinimum(new BigDecimal("5000.00"))
                .entranceFee(new BigDecimal("2000.00")).loanMultiple(new BigDecimal("2.00")).maxLoanMonths(12)
                .loanInterestRate(new BigDecimal("5.00")).guarantorsRequired(2).build();
        society.setId(1L);
        adaUser = user(100, "Ada", "Obi");
        bolaUser = user(101, "Bola", "Ade");
        chidiUser = user(102, "Chidi", "Eze");
        officer = user(200, "Olu", "Officer");
        ada = staff(10, "UI/1", adaUser);
        bola = staff(11, "UI/2", bolaUser);
        chidi = staff(12, "UI/3", chidiUser);
        adaM = member(5, ada);
        bolaM = member(6, bola);
        chidiM = member(7, chidi);
        when(societies.findById(1L)).thenReturn(Optional.of(society));
        when(ledger.findByMembershipOrderByEntryDateAscIdAsc(any()))
                .thenAnswer(inv -> books.getOrDefault(inv.getArgument(0), List.of()));
        when(memberships.findBySocietyAndStatus(society, MembershipStatus.ACTIVE)).thenReturn(List.of(adaM, bolaM, chidiM));
        when(runs.findByPeriod(anyString())).thenReturn(Optional.empty());
        when(memberships.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(requests.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(loans.save(any())).thenAnswer(inv -> {
            CooperativeLoan l = inv.getArgument(0);
            if (l.getId() == null) l.setId(70L);
            return l;
        });
        when(guarantors.save(any())).thenAnswer(inv -> { savedGuarantors.add(inv.getArgument(0)); return inv.getArgument(0); });
        when(guarantors.findByLoanOrderByIdAsc(any())).thenAnswer(inv -> List.copyOf(savedGuarantors));
    }

    // ---- joining ----

    @Test
    void joiningNeedsAtLeastTheMinimumAndOneOpenMembershipPerSociety() {
        when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));

        assertThatThrownBy(() -> service.join(new JoinRequest(1L, new BigDecimal("4999.99")), adaUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least ₦5,000.00 a month");

        MembershipResponse applied = service.join(new JoinRequest(1L, new BigDecimal("8000")), adaUser);
        assertThat(applied.status()).isEqualTo(MembershipStatus.APPLIED);
        assertThat(applied.monthlyAmount()).isEqualByComparingTo("8000");

        when(memberships.existsBySocietyAndStaffProfileAndStatusIn(eq(society), eq(ada), anyCollection())).thenReturn(true);
        assertThatThrownBy(() -> service.join(new JoinRequest(1L, new BigDecimal("8000")), adaUser))
                .hasMessageContaining("already a member");

        ada.setEmploymentStatus(EmploymentStatus.SEPARATED);
        assertThatThrownBy(() -> service.join(new JoinRequest(1L, new BigDecimal("8000")), adaUser))
                .hasMessageContaining("Only staff on the payroll");
    }

    @Test
    void approvalStartsSavingsInTheFirstMonthNotYetFinalized() {
        adaM.setStatus(MembershipStatus.APPLIED);
        adaM.setStartPeriod(null);
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        PayrollRun marchRun = PayrollRun.builder().period("2027-03").status(RunStatus.FINALIZED).build();
        when(runs.findByPeriod("2027-03")).thenReturn(Optional.of(marchRun));

        MembershipResponse approved = service.approveMembership(5L, new DecisionRequest(null), officer);

        assertThat(approved.status()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(approved.startPeriod()).isEqualTo("2027-04");
        verify(notifications).notify(eq(adaUser), contains("from April 2027, plus the entrance fee of ₦2,000.00 once"), eq("/my-cooperative"));
    }

    @Test
    void officersCannotDecideTheirOwnApplication() {
        adaM.setStatus(MembershipStatus.APPLIED);
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        assertThatThrownBy(() -> service.approveMembership(5L, null, adaUser)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aManualStandingDeductionForCooperativeSavingsIsFlagged() {
        when(standingDeductions.findByStaffProfileOrderByStartPeriodDesc(ada)).thenReturn(List.of(
                StandingDeduction.builder().staffProfile(ada).name("Cooperative savings").monthlyAmount(new BigDecimal("5000"))
                        .startPeriod("2026-01").build()));
        when(memberships.findByStatusInOrderByAppliedOnDescIdDesc(anyCollection())).thenReturn(List.of(adaM, bolaM));

        List<MembershipResponse> members = service.listMembers();

        assertThat(members.get(0).standingDeductionWarning()).contains("deducted twice");
        assertThat(members.get(1).standingDeductionWarning()).isNull();
    }

    // ---- statement ----

    @Test
    void theStatementRunsABalanceThatLeavesOutTheEntranceFee() {
        books.put(adaM, List.of(
                entry(adaM, EntryType.ENTRANCE_FEE, "2027-01", "2000"),
                entry(adaM, EntryType.SAVINGS, "2027-01", "10000"),
                entry(adaM, EntryType.SAVINGS, "2027-02", "10000"),
                withdrawal(adaM, LocalDate.of(2027, 2, 20), "4000"),
                entry(adaM, EntryType.SAVINGS, "2027-03", "12000")));
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        when(ledger.existsByMembershipAndEntryType(adaM, EntryType.ENTRANCE_FEE)).thenReturn(true);

        MembershipDetail d = service.memberDetail(5L);

        assertThat(d.statement()).extracting(StatementLine::balance).extracting(BigDecimal::toPlainString)
                .containsExactly("0.00", "10000.00", "20000.00", "16000.00", "28000.00");
        assertThat(d.statement().get(0).description()).contains("not part of savings");
        assertThat(d.membership().balance()).isEqualByComparingTo("28000");
        assertThat(d.membership().entranceFeePaid()).isTrue();
        assertThat(d.loanLimit().available()).isEqualByComparingTo("56000");
        assertThat(d.possibleGuarantors()).extracting(MemberOption::staffName).containsExactly("Bola Ade", "Chidi Eze");
    }

    // ---- member requests ----

    @Test
    void anApprovedChangeTakesEffectTheMonthAfterApproval() {
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        RequestResponse asked = service.changeAmount(5L, new ChangeAmountRequest(new BigDecimal("15000"), "Promotion"), adaUser);
        assertThat(asked.status()).isEqualTo(RequestStatus.PENDING);

        CooperativeRequest r = CooperativeRequest.builder().membership(adaM).kind(RequestKind.CHANGE_AMOUNT)
                .amount(new BigDecimal("15000.00")).build();
        r.setId(30L);
        when(requests.findById(30L)).thenReturn(Optional.of(r));

        RequestResponse approved = service.approveRequest(30L, null, officer);

        assertThat(approved.status()).isEqualTo(RequestStatus.APPROVED);
        assertThat(approved.effectivePeriod()).isEqualTo("2027-04");
        verify(notifications).notify(eq(adaUser), contains("change to ₦15,000.00 from April 2027"), eq("/my-cooperative"));
        assertThatThrownBy(() -> service.changeAmount(5L, new ChangeAmountRequest(new BigDecimal("1000"), null), adaUser))
                .hasMessageContaining("at least");
    }

    @Test
    void withdrawalsCannotTouchSavingsThatSecureALoanAndArePaidOutsidePayroll() {
        books.put(adaM, new ArrayList<>(List.of(entry(adaM, EntryType.SAVINGS, "2027-01", "30000"))));
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        CooperativeLoan loan = CooperativeLoan.builder().membership(adaM).principal(new BigDecimal("20000"))
                .totalRepayable(new BigDecimal("20000.00")).months(4).installment(new BigDecimal("5000.00"))
                .status(CoopLoanStatus.ACTIVE).purpose("x").build();
        loan.setId(71L);
        when(loans.findByMembershipAndStatusIn(eq(adaM), anyCollection()))
                .thenAnswer(inv -> ((Collection<?>) inv.getArgument(1)).contains(CoopLoanStatus.ACTIVE) ? List.of(loan) : List.of());

        // 30,000 saved, 20,000 owed at 2x: 10,000 of savings secure the loan, so 20,000 can come out
        assertThatThrownBy(() -> service.withdraw(5L, new WithdrawalRequest(new BigDecimal("20000.01"), "Rent"), adaUser))
                .hasMessageContaining("at most ₦20,000.00");
        service.withdraw(5L, new WithdrawalRequest(new BigDecimal("20000"), "Rent"), adaUser);

        CooperativeRequest w = CooperativeRequest.builder().membership(adaM).kind(RequestKind.WITHDRAWAL)
                .amount(new BigDecimal("20000.00")).reason("Rent").build();
        w.setId(31L);
        when(requests.findById(31L)).thenReturn(Optional.of(w));
        when(requests.findByMembershipAndKindAndStatusIn(eq(adaM), eq(RequestKind.WITHDRAWAL), anyCollection())).thenReturn(List.of(w));

        assertThat(service.approveRequest(31L, null, officer).status()).isEqualTo(RequestStatus.APPROVED);
        assertThatThrownBy(() -> service.recordPayment(31L, new PaymentRequest(LocalDate.of(2027, 3, 11), "TRF-1"), officer))
                .hasMessageContaining("future");

        RequestResponse paid = service.recordPayment(31L, new PaymentRequest(LocalDate.of(2027, 3, 10), "TRF-1"), officer);

        assertThat(paid.status()).isEqualTo(RequestStatus.PAID);
        verify(ledger).save(argThat(e -> e.getEntryType() == EntryType.WITHDRAWAL && e.getAmount().compareTo(new BigDecimal("20000")) == 0
                && e.getRequestId() == 31L && e.getPayrollRunId() == null));
        verify(notifications).notify(eq(adaUser), contains("has been paid to you (ref TRF-1)"), eq("/my-cooperative"));
    }

    // ---- loans ----

    @Test
    void loansAreLimitedToTheMultipleOfSavingsLessWhatIsOwed() {
        books.put(adaM, List.of(entry(adaM, EntryType.SAVINGS, "2027-01", "50000")));
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        when(memberships.findById(6L)).thenReturn(Optional.of(bolaM));
        when(memberships.findById(7L)).thenReturn(Optional.of(chidiM));

        assertThatThrownBy(() -> service.applyForLoan(5L, new LoanApplication(new BigDecimal("100000.01"), 10, "Car", List.of(6L, 7L)), adaUser))
                .hasMessageContaining("at most ₦100,000.00");
        assertThatThrownBy(() -> service.applyForLoan(5L, new LoanApplication(new BigDecimal("1000"), 13, "Car", List.of(6L, 7L)), adaUser))
                .hasMessageContaining("within 12 months");

        LoanResponse loan = service.applyForLoan(5L, new LoanApplication(new BigDecimal("100000"), 10, "Car", List.of(6L, 7L)), adaUser);

        assertThat(loan.status()).isEqualTo(CoopLoanStatus.AWAITING_GUARANTORS);
        assertThat(loan.totalRepayable()).isEqualByComparingTo("105000");
        assertThat(loan.installment()).isEqualByComparingTo("10500");
        assertThat(loan.schedule()).hasSize(10);
        assertThat(savedGuarantors).extracting(g -> g.getMembership().getId()).containsExactly(6L, 7L);
        verify(notifications).notify(eq(bolaUser), contains("named you as a guarantor"), eq("/my-cooperative"));

        CooperativeLoan active = CooperativeLoan.builder().membership(adaM).principal(new BigDecimal("40000"))
                .totalRepayable(new BigDecimal("40000.00")).months(4).installment(new BigDecimal("10000.00"))
                .status(CoopLoanStatus.ACTIVE).purpose("x").build();
        active.setId(72L);
        when(loans.findByMembershipAndStatusIn(eq(adaM), anyCollection()))
                .thenAnswer(inv -> ((Collection<?>) inv.getArgument(1)).contains(CoopLoanStatus.ACTIVE) ? List.of(active) : List.of());
        assertThatThrownBy(() -> service.applyForLoan(5L, new LoanApplication(new BigDecimal("60000.01"), 10, "Car", List.of(6L, 7L)), adaUser))
                .hasMessageContaining("at most ₦60,000.00").hasMessageContaining("less the ₦40,000.00 you still owe");
    }

    @Test
    void guarantorsMustBeOtherActiveMembersOfTheSameSociety() {
        books.put(adaM, List.of(entry(adaM, EntryType.SAVINGS, "2027-01", "50000")));
        when(memberships.findById(5L)).thenReturn(Optional.of(adaM));
        when(memberships.findById(6L)).thenReturn(Optional.of(bolaM));
        CooperativeSociety other = CooperativeSociety.builder().name("Other").monthlyMinimum(BigDecimal.ONE).build();
        other.setId(2L);
        CooperativeMembership outsider = member(8, chidi);
        outsider.setSociety(other);
        when(memberships.findById(8L)).thenReturn(Optional.of(outsider));
        LoanApplication base = new LoanApplication(new BigDecimal("1000"), 2, "x", List.of());

        assertThatThrownBy(() -> service.applyForLoan(5L, withGuarantors(base, 6L), adaUser)).hasMessageContaining("need 2 guarantors");
        assertThatThrownBy(() -> service.applyForLoan(5L, withGuarantors(base, 6L, 6L), adaUser)).hasMessageContaining("only once");
        assertThatThrownBy(() -> service.applyForLoan(5L, withGuarantors(base, 6L, 5L), adaUser)).hasMessageContaining("your own loan");
        assertThatThrownBy(() -> service.applyForLoan(5L, withGuarantors(base, 6L, 8L), adaUser)).hasMessageContaining("is not a member of Staff Thrift");
        bolaM.setStatus(MembershipStatus.APPLIED);
        when(memberships.findById(7L)).thenReturn(Optional.of(chidiM));
        assertThatThrownBy(() -> service.applyForLoan(5L, withGuarantors(base, 6L, 7L), adaUser)).hasMessageContaining("Bola Ade is not a member");
    }

    @Test
    void theLoanGoesToTheOfficerOnlyOnceEveryGuarantorConfirmsAndThenRepaysThroughPayroll() {
        CooperativeLoan loan = CooperativeLoan.builder().membership(adaM).principal(new BigDecimal("30000.00"))
                .totalRepayable(new BigDecimal("31500.00")).months(3).installment(new BigDecimal("10500.00"))
                .purpose("Rent").build();
        loan.setId(70L);
        LoanGuarantor gb = guarantor(80, loan, bolaM);
        LoanGuarantor gc = guarantor(81, loan, chidiM);
        savedGuarantors.addAll(List.of(gb, gc));
        when(guarantors.findById(80L)).thenReturn(Optional.of(gb));
        when(guarantors.findById(81L)).thenReturn(Optional.of(gc));
        when(loans.findById(70L)).thenReturn(Optional.of(loan));
        when(staffProfiles.findByUser(bolaUser)).thenReturn(Optional.of(bola));
        when(memberships.findByStaffProfileAndStatus(bola, MembershipStatus.ACTIVE)).thenReturn(List.of(bolaM));
        when(guarantors.findByMembershipInAndStatus(List.of(bolaM), GuarantorStatus.PENDING)).thenReturn(List.of(gb));

        List<PendingAction> waiting = service.pendingActions(bolaUser, Set.of());
        assertThat(waiting).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("Confirm a loan guarantee for Ada Obi");
            assertThat(a.link()).isEqualTo("/my-cooperative");
        });

        assertThatThrownBy(() -> service.answerGuarantee(80L, new GuarantorAnswer(true, null), chidiUser)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.answerGuarantee(80L, new GuarantorAnswer(true, null), bolaUser).status()).isEqualTo(CoopLoanStatus.AWAITING_GUARANTORS);
        assertThatThrownBy(() -> service.approveLoan(70L, null, officer)).hasMessageContaining("not all confirmed");

        assertThat(service.answerGuarantee(81L, new GuarantorAnswer(true, "Happy to"), chidiUser).status()).isEqualTo(CoopLoanStatus.PENDING_APPROVAL);
        verify(notifications).notify(eq(adaUser), contains("guarantors have confirmed"), eq("/my-cooperative"));

        books.put(adaM, List.of(entry(adaM, EntryType.SAVINGS, "2027-01", "20000")));
        LoanResponse approved = service.approveLoan(70L, new DecisionRequest("OK"), officer);
        assertThat(approved.status()).isEqualTo(CoopLoanStatus.ACTIVE);
        assertThat(approved.startPeriod()).isEqualTo("2027-04");
        assertThat(approved.schedule()).extracting(ScheduleLine::period).containsExactly("2027-04", "2027-05", "2027-06");
        assertThat(approved.schedule()).extracting(ScheduleLine::amount).extracting(BigDecimal::toPlainString)
                .containsExactly("10500.00", "10500.00", "10500.00");
    }

    @Test
    void aGuarantorWhoDeclinesClosesTheApplication() {
        CooperativeLoan loan = CooperativeLoan.builder().membership(adaM).principal(new BigDecimal("30000.00"))
                .totalRepayable(new BigDecimal("30000.00")).months(3).installment(new BigDecimal("10000.00")).purpose("Rent").build();
        loan.setId(70L);
        LoanGuarantor gb = guarantor(80, loan, bolaM);
        savedGuarantors.add(gb);
        when(guarantors.findById(80L)).thenReturn(Optional.of(gb));

        LoanResponse r = service.answerGuarantee(80L, new GuarantorAnswer(false, "Not this time"), bolaUser);

        assertThat(r.status()).isEqualTo(CoopLoanStatus.DECLINED);
        assertThat(r.decisionNote()).isEqualTo("Bola Ade declined to guarantee the loan");
        verify(notifications).notify(eq(adaUser), contains("declined to guarantee"), eq("/my-cooperative"));
    }

    @Test
    void theScheduleShiftsWhenAMonthIsMissedAndShowsWhatIsPaid() {
        CooperativeLoan loan = CooperativeLoan.builder().membership(adaM).principal(new BigDecimal("25000.00"))
                .totalRepayable(new BigDecimal("25000.00")).months(3).installment(new BigDecimal("10000.00"))
                .startPeriod("2027-01").status(CoopLoanStatus.ACTIVE).purpose("x").build();
        loan.setId(73L);
        when(repayments.findByLoanOrderByPaidOnAscIdAsc(loan)).thenReturn(List.of(
                CoopLoanRepayment.builder().loan(loan).amount(new BigDecimal("10000.00")).source(RepaymentSource.PAYROLL)
                        .period("2027-02").paidOn(LocalDate.of(2027, 2, 28)).build()));
        when(loans.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(loan));

        LoanResponse r = service.listLoans().get(0);

        assertThat(r.outstanding()).isEqualByComparingTo("15000");
        assertThat(r.schedule()).extracting(ScheduleLine::period).containsExactly("2027-02", "2027-03", "2027-04");
        assertThat(r.schedule()).extracting(ScheduleLine::settled).containsExactly(true, false, false);
        assertThat(r.schedule().get(2).amount()).isEqualByComparingTo("5000");
    }

    // ---- contributions ----

    @Test
    void contributionsListWhatPayrollDeductedAndExportAsCsv() {
        LedgerEntry fee = entry(adaM, EntryType.ENTRANCE_FEE, "2027-03", "2000");
        LedgerEntry sav = entry(adaM, EntryType.SAVINGS, "2027-03", "10000");
        LedgerEntry bolaSav = entry(bolaM, EntryType.SAVINGS, "2027-03", "6000");
        LedgerEntry withdrawn = withdrawal(adaM, LocalDate.of(2027, 3, 5), "1000");
        withdrawn.setPeriod("2027-03");
        when(ledger.findByPeriodOrderByIdAsc("2027-03")).thenReturn(List.of(bolaSav, fee, sav, withdrawn));
        CooperativeLoan loan = CooperativeLoan.builder().membership(adaM).build();
        when(repayments.findByPeriodOrderByIdAsc("2027-03")).thenReturn(List.of(
                CoopLoanRepayment.builder().loan(loan).amount(new BigDecimal("5000")).source(RepaymentSource.PAYROLL).period("2027-03").build()));

        Contributions c = service.contributions("2027-03", null);

        assertThat(c.rows()).extracting(ContributionRow::staffNumber).containsExactly("UI/1", "UI/2");
        assertThat(c.rows().get(0).total()).isEqualByComparingTo("17000");
        assertThat(c.total()).isEqualByComparingTo("23000");
        String csv = new String(service.contributionsCsv("2027-03", null), StandardCharsets.UTF_8);
        assertThat(csv.lines()).containsExactly(
                "Month,Society,Staff number,Name,Savings,Entrance fee,Loan repayment,Total",
                "2027-03,Staff Thrift,UI/1,Ada Obi,10000.00,2000.00,5000.00,17000.00",
                "2027-03,Staff Thrift,UI/2,Bola Ade,6000.00,0.00,0.00,6000.00",
                "2027-03,Total,,,16000.00,2000.00,5000.00,23000.00");
        assertThatThrownBy(() -> service.contributions("March", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void officersSeeTheirQueues() {
        when(memberships.countByStatus(MembershipStatus.APPLIED)).thenReturn(2L);
        when(loans.countByStatus(CoopLoanStatus.PENDING_APPROVAL)).thenReturn(1L);
        when(requests.countByKindAndStatus(RequestKind.WITHDRAWAL, RequestStatus.APPROVED)).thenReturn(3L);

        assertThat(service.pendingActions(officer, Set.of("COOPERATIVE_MANAGE")))
                .extracting(PendingAction::title, PendingAction::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Cooperative applications to decide", 2),
                        org.assertj.core.groups.Tuple.tuple("Cooperative loans to decide", 1),
                        org.assertj.core.groups.Tuple.tuple("Cooperative withdrawals to pay", 3));
        assertThat(service.pendingActions(officer, Set.of())).isEmpty();
    }

    // ---- fixtures ----

    private static LoanApplication withGuarantors(LoanApplication a, Long... ids) {
        return new LoanApplication(a.amount(), a.months(), a.purpose(), List.of(ids));
    }

    private static User user(long id, String first, String last) {
        User u = User.builder().firstName(first).lastName(last).username(first.toLowerCase()).build();
        u.setId(id);
        return u;
    }

    private static StaffProfile staff(long id, String number, User u) {
        StaffProfile p = StaffProfile.builder().staffNumber(number).user(u).build();
        p.setId(id);
        return p;
    }

    private CooperativeMembership member(long id, StaffProfile p) {
        CooperativeMembership m = CooperativeMembership.builder().society(society).staffProfile(p)
                .monthlyAmount(new BigDecimal("10000.00")).status(MembershipStatus.ACTIVE)
                .appliedOn(LocalDate.of(2026, 12, 1)).startPeriod("2027-01").build();
        m.setId(id);
        return m;
    }

    private static long nextId = 1000;

    private static LedgerEntry entry(CooperativeMembership m, EntryType type, String period, String amount) {
        LedgerEntry e = LedgerEntry.builder().membership(m).entryType(type).period(period)
                .entryDate(YearMonth.parse(period).atEndOfMonth()).amount(new BigDecimal(amount)).payrollRunId(1L).build();
        e.setId(nextId++);
        return e;
    }

    private static LedgerEntry withdrawal(CooperativeMembership m, LocalDate on, String amount) {
        LedgerEntry e = LedgerEntry.builder().membership(m).entryType(EntryType.WITHDRAWAL).entryDate(on)
                .amount(new BigDecimal(amount)).requestId(1L).note("Withdrawal, ref T1").build();
        e.setId(nextId++);
        return e;
    }

    private static LoanGuarantor guarantor(long id, CooperativeLoan loan, CooperativeMembership m) {
        LoanGuarantor g = LoanGuarantor.builder().loan(loan).membership(m).build();
        g.setId(id);
        return g;
    }
}
