package com.uniservice.loans.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.loans.config.LoanProperties;
import com.uniservice.loans.dto.LoanDtos.*;
import com.uniservice.loans.entity.*;
import com.uniservice.loans.repository.LoanRepaymentRepository;
import com.uniservice.loans.repository.StaffLoanRepository;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayslipLine;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.*;
import java.util.*;

/**
 * Salary advances and loans repaid through payroll, and standing deductions such as cooperative savings.
 * Repayments are only recorded when a payroll run is finalized, so recalculating a draft run changes nothing.
 */
@Service
@RequiredArgsConstructor
public class LoanService {

    public static final String LOAN_REF = "LOAN:";
    public static final String DEDUCTION_REF = "DED:";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final Set<EmploymentStatus> ON_PAYROLL = EnumSet.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);

    private final StaffLoanRepository loans;
    private final LoanRepaymentRepository repayments;
    private final StandingDeductionRepository deductions;
    private final StaffProfileRepository staffProfiles;
    private final SalaryScaleRepository scales;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final UserRepository users;
    private final NotificationService notifications;
    private final LoanProperties props;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyLoans mine(User user) {
        StaffProfile p = profileOf(user);
        return new MyLoans(
                loans.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList(),
                deductions.findByStaffProfileOrderByStartPeriodDesc(p).stream().map(this::toResponse).toList(),
                limits(p, null));
    }

    @Transactional
    public LoanResponse apply(ApplyRequest request, User user) {
        StaffProfile p = profileOf(user);
        if (!ON_PAYROLL.contains(p.getEmploymentStatus())) {
            throw new IllegalArgumentException("Only staff on the payroll can request a loan");
        }
        if (loans.existsByStaffProfileAndStatus(p, LoanStatus.REQUESTED)) {
            throw new IllegalArgumentException("You already have a request waiting for a decision. Cancel it or wait for the outcome.");
        }
        Limits limits = limits(p, null);
        if (limits.monthlyBasic() == null) {
            throw new IllegalArgumentException("Your grade and step have no salary scale yet, so payroll could not deduct "
                    + "repayments. Ask HR to complete your pay details first.");
        }
        BigDecimal amount = money(request.amount());
        checkTerms(p, request.kind(), amount, request.months(), limits);
        BigDecimal installment = installment(amount, request.months());
        if (installment.compareTo(limits.availableMonthly()) > 0) {
            throw new IllegalArgumentException("Repaying " + naira(installment) + " a month is more than the "
                    + naira(limits.availableMonthly()) + " you can still commit each month. Borrow less or spread it over more months.");
        }
        StaffLoan loan = StaffLoan.builder().staffProfile(p).kind(request.kind()).principal(amount)
                .interestRate(BigDecimal.ZERO).totalRepayable(amount).months(request.months()).installment(installment)
                .purpose(request.purpose().trim()).build();
        loan.setCreatedBy(user.getUsername());
        loan.setUpdatedBy(user.getUsername());
        loans.save(loan);
        for (User finance : users.findByRoles_NameAndEnabledTrue("FINANCE_OFFICER")) {
            notifications.notify(finance, name(p) + " asked for a " + request.kind().label().toLowerCase(Locale.ROOT)
                    + " of " + naira(amount) + " over " + months(request.months()) + ".", "/loans");
        }
        return toResponse(loan);
    }

    @Transactional
    public LoanResponse cancel(Long id, User user) {
        StaffLoan loan = find(id);
        if (!isOwner(loan, user)) throw new AccessDeniedException("Not your loan");
        if (loan.getStatus() != LoanStatus.REQUESTED) {
            throw new IllegalArgumentException("Only a request still waiting for a decision can be cancelled");
        }
        loan.setStatus(LoanStatus.CANCELLED);
        touch(loan, user);
        return toResponse(loans.save(loan));
    }

    // ---- finance ----

    @Transactional(readOnly = true)
    public List<LoanResponse> list(List<LoanStatus> statuses) {
        Collection<LoanStatus> wanted = statuses == null || statuses.isEmpty() ? EnumSet.allOf(LoanStatus.class) : statuses;
        return loans.findByStatusInOrderByCreatedAtDesc(wanted).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public Limits limitsFor(Long loanId) {
        StaffLoan loan = find(loanId);
        return limits(loan.getStaffProfile(), loan);
    }

    @Transactional
    public LoanResponse approve(Long id, ApproveRequest request, User actor) {
        StaffLoan loan = decidable(id, actor);
        YearMonth start = YearMonth.parse(request.startPeriod());
        if (start.isBefore(YearMonth.now(clock))) {
            throw new IllegalArgumentException("Repayments cannot start in a month that has passed");
        }
        runs.findByPeriod(start.toString()).filter(r -> r.getStatus() == RunStatus.FINALIZED).ifPresent(r -> {
            throw new IllegalArgumentException("Payroll for " + start + " is already finalized. Start repayments the month after.");
        });
        if (request.interestRate().compareTo(props.getMaxInterestRate()) > 0) {
            throw new IllegalArgumentException("Interest cannot be more than " + props.getMaxInterestRate().stripTrailingZeros().toPlainString() + "%");
        }
        int months = request.months() == null ? loan.getMonths() : request.months();
        Limits limits = limits(loan.getStaffProfile(), loan);
        if (limits.monthlyBasic() == null) {
            throw new IllegalArgumentException("This staff member's grade and step have no salary scale, so payroll could not deduct repayments");
        }
        checkTerms(loan.getStaffProfile(), loan.getKind(), loan.getPrincipal(), months, limits);
        BigDecimal rate = request.interestRate().setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = money(loan.getPrincipal().multiply(BigDecimal.ONE.add(rate.divide(HUNDRED, 6, RoundingMode.HALF_UP))));
        BigDecimal installment = installment(total, months);
        if (installment.compareTo(limits.availableMonthly()) > 0) {
            throw new IllegalArgumentException("A monthly repayment of " + naira(installment) + " is more than the "
                    + naira(limits.availableMonthly()) + " this staff member can still commit. Spread it over more months or reject it.");
        }
        loan.setInterestRate(rate);
        loan.setTotalRepayable(total);
        loan.setMonths(months);
        loan.setInstallment(installment);
        loan.setStartPeriod(start.toString());
        loan.setStatus(LoanStatus.ACTIVE);
        decide(loan, request.comment(), actor);
        notifyStaff(loan, "Your " + loan.getKind().label().toLowerCase(Locale.ROOT) + " of " + naira(loan.getPrincipal())
                + " was approved. " + naira(installment) + " a month will be deducted from your pay from " + monthName(start) + ".");
        return toResponse(loans.save(loan));
    }

    @Transactional
    public LoanResponse reject(Long id, RejectRequest request, User actor) {
        StaffLoan loan = decidable(id, actor);
        loan.setStatus(LoanStatus.REJECTED);
        decide(loan, request.comment(), actor);
        notifyStaff(loan, "Your " + loan.getKind().label().toLowerCase(Locale.ROOT) + " request was not approved: "
                + request.comment().trim());
        return toResponse(loans.save(loan));
    }

    /** A repayment made outside payroll, such as paying off the balance early. */
    @Transactional
    public LoanResponse recordPayment(Long id, PaymentRequest request, User actor) {
        StaffLoan loan = find(id);
        if (loan.getStatus() != LoanStatus.ACTIVE) {
            throw new IllegalArgumentException("Payments can only be recorded against an active loan");
        }
        if (request.paidOn().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("The payment date cannot be in the future");
        }
        BigDecimal amount = money(request.amount());
        BigDecimal outstanding = outstanding(loan);
        if (amount.compareTo(outstanding) > 0) {
            throw new IllegalArgumentException("Only " + naira(outstanding) + " is outstanding on this loan");
        }
        repayments.save(LoanRepayment.builder().loan(loan).amount(amount).source(RepaymentSource.MANUAL)
                .paidOn(request.paidOn()).note(blankToNull(request.note())).recordedBy(actor.getUsername()).build());
        completeIfRepaid(loan, actor.getUsername());
        return toResponse(loans.save(loan));
    }

    @Transactional(readOnly = true)
    public long countRequested() {
        return loans.countByStatus(LoanStatus.REQUESTED);
    }

    // ---- standing deductions ----

    /** Staff on the payroll, for choosing whom a standing deduction applies to. */
    @Transactional(readOnly = true)
    public List<StaffOption> payrollStaff() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(p -> ON_PAYROLL.contains(p.getEmploymentStatus()))
                .map(p -> new StaffOption(p.getId(), name(p), p.getStaffNumber()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional(readOnly = true)
    public List<DeductionResponse> listDeductions() {
        return deductions.findAllByOrderByStartPeriodDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public DeductionResponse addDeduction(DeductionRequest request, User actor) {
        StaffProfile p = staffProfiles.findById(request.staffProfileId())
                .orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
        if (request.endPeriod() != null && YearMonth.parse(request.endPeriod()).isBefore(YearMonth.parse(request.startPeriod()))) {
            throw new IllegalArgumentException("The last month cannot be before the first");
        }
        StandingDeduction d = StandingDeduction.builder().staffProfile(p).name(request.name().trim())
                .monthlyAmount(money(request.monthlyAmount())).startPeriod(request.startPeriod())
                .endPeriod(request.endPeriod()).note(blankToNull(request.note())).build();
        d.setCreatedBy(actor.getUsername());
        d.setUpdatedBy(actor.getUsername());
        deductions.save(d);
        if (p.getUser() != null) {
            notifications.notify(p.getUser(), naira(d.getMonthlyAmount()) + " a month for " + d.getName()
                    + " will be deducted from your pay from " + monthName(YearMonth.parse(d.getStartPeriod())) + ".", "/my-loans");
        }
        return toResponse(d);
    }

    /** Stops a standing deduction after the given month. Months already finalized are not changed. */
    @Transactional
    public DeductionResponse stopDeduction(Long id, StopRequest request, User actor) {
        StandingDeduction d = deductions.findById(id).orElseThrow(() -> new NoSuchElementException("Deduction not found"));
        YearMonth last = YearMonth.parse(request.lastPeriod());
        if (last.isBefore(YearMonth.parse(d.getStartPeriod()).minusMonths(1))) {
            throw new IllegalArgumentException("The last month cannot be before the deduction started");
        }
        YearMonth lastFinalized = runs.findAllByOrderByPeriodDesc().stream().filter(r -> r.getStatus() == RunStatus.FINALIZED)
                .map(r -> YearMonth.parse(r.getPeriod())).findFirst().orElse(null);
        if (lastFinalized != null && last.isBefore(lastFinalized) && !YearMonth.parse(d.getStartPeriod()).isAfter(lastFinalized)) {
            throw new IllegalArgumentException("Payroll up to " + lastFinalized + " is finalized. The last month must be " + lastFinalized + " or later.");
        }
        d.setEndPeriod(last.toString());
        d.setUpdatedBy(actor.getUsername());
        d.setUpdatedAt(Instant.now());
        return toResponse(deductions.save(d));
    }

    // ---- payroll ----

    /** Payslip lines for one staff member in one payroll month: loan installments and standing deductions. */
    @Transactional(readOnly = true)
    public List<PayrollLine> payrollLines(StaffProfile staff, YearMonth period) {
        List<PayrollLine> out = new ArrayList<>();
        for (StaffLoan loan : loans.findByStaffProfileAndStatus(staff, LoanStatus.ACTIVE)) {
            if (loan.getStartPeriod() == null || YearMonth.parse(loan.getStartPeriod()).isAfter(period)) continue;
            BigDecimal due = loan.getInstallment().min(outstanding(loan));
            if (due.signum() > 0) {
                out.add(new PayrollLine(loan.getKind().label() + " #" + loan.getId(), due, LOAN_REF + loan.getId()));
            }
        }
        for (StandingDeduction d : deductions.findByStaffProfileOrderByStartPeriodDesc(staff)) {
            if (activeIn(d, period)) out.add(new PayrollLine(d.getName(), d.getMonthlyAmount(), DEDUCTION_REF + d.getId()));
        }
        return out;
    }

    public record PayrollLine(String name, BigDecimal amount, String reference) {}

    /** Records the loan installments on a run's payslips once the run is final. Runs inside the finalizing transaction. */
    @EventListener
    @Transactional
    public void onPayrollFinalized(PayrollRunFinalizedEvent event) {
        PayrollRun run = runs.findById(event.runId()).orElseThrow();
        LocalDate paidOn = YearMonth.parse(event.period()).atEndOfMonth();
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            for (PayslipLine line : slip.getLines()) {
                if (line.getReference() == null || !line.getReference().startsWith(LOAN_REF)) continue;
                Long loanId = Long.valueOf(line.getReference().substring(LOAN_REF.length()));
                StaffLoan loan = loans.findById(loanId).orElse(null);
                if (loan == null || loan.getStatus() != LoanStatus.ACTIVE
                        || repayments.existsByLoanAndSourceAndPeriod(loan, RepaymentSource.PAYROLL, event.period())) {
                    continue;
                }
                BigDecimal amount = line.getAmount().min(outstanding(loan));
                if (amount.signum() <= 0) continue;
                repayments.save(LoanRepayment.builder().loan(loan).amount(amount).source(RepaymentSource.PAYROLL)
                        .period(event.period()).paidOn(paidOn).note("Payroll " + event.period())
                        .recordedBy(event.finalizedBy()).build());
                if (completeIfRepaid(loan, event.finalizedBy())) loans.save(loan);
            }
        }
    }

    // ---- rules ----

    private void checkTerms(StaffProfile p, LoanKind kind, BigDecimal amount, int months, Limits limits) {
        if (kind == LoanKind.SALARY_ADVANCE) {
            if (months > props.getAdvanceMaxMonths()) {
                throw new IllegalArgumentException("A salary advance must be repaid within " + months(props.getAdvanceMaxMonths()));
            }
            if (amount.compareTo(limits.maxAdvance()) > 0) {
                throw new IllegalArgumentException("A salary advance can be at most " + naira(limits.maxAdvance()));
            }
            boolean otherAdvance = loans.findByStaffProfileAndStatus(p, LoanStatus.ACTIVE).stream()
                    .anyMatch(l -> l.getKind() == LoanKind.SALARY_ADVANCE);
            if (otherAdvance) {
                throw new IllegalArgumentException("A salary advance is still being repaid. Only one can run at a time.");
            }
        } else {
            if (months > props.getLoanMaxMonths()) {
                throw new IllegalArgumentException("A loan must be repaid within " + months(props.getLoanMaxMonths()));
            }
            if (amount.compareTo(limits.maxLoan()) > 0) {
                throw new IllegalArgumentException("A loan can be at most " + naira(limits.maxLoan()));
            }
        }
    }

    /** Monthly basic and how much of it is already committed, leaving out one loan if given (the one being decided). */
    private Limits limits(StaffProfile p, StaffLoan except) {
        BigDecimal basic = (p.getGradeLevel() == null || p.getGradeStep() == null) ? null
                : scales.findByGradeLevelAndGradeStep(p.getGradeLevel(), p.getGradeStep())
                .map(s -> s.getAnnualBasic().divide(TWELVE, 2, RoundingMode.HALF_UP)).orElse(null);
        YearMonth now = YearMonth.now(clock);
        BigDecimal committed = loans.findByStaffProfileAndStatus(p, LoanStatus.ACTIVE).stream()
                .filter(l -> except == null || !l.getId().equals(except.getId()))
                .map(l -> l.getInstallment().min(outstanding(l))).reduce(BigDecimal.ZERO, BigDecimal::add)
                .add(deductions.findByStaffProfileOrderByStartPeriodDesc(p).stream()
                        .filter(d -> d.getEndPeriod() == null || !YearMonth.parse(d.getEndPeriod()).isBefore(now))
                        .map(StandingDeduction::getMonthlyAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        if (basic == null) {
            return new Limits(null, BigDecimal.ZERO, money(committed), BigDecimal.ZERO, BigDecimal.ZERO,
                    props.getAdvanceMaxMonths(), BigDecimal.ZERO, props.getLoanMaxMonths());
        }
        BigDecimal max = money(basic.multiply(props.getMaxRepaymentPercent()).divide(HUNDRED, 2, RoundingMode.DOWN));
        BigDecimal available = max.subtract(committed).max(BigDecimal.ZERO);
        return new Limits(basic, max, money(committed), money(available),
                money(basic.multiply(props.getAdvanceMaxBasicMultiple())), props.getAdvanceMaxMonths(),
                money(basic.multiply(props.getLoanMaxBasicMultiple())), props.getLoanMaxMonths());
    }

    private StaffLoan decidable(Long id, User actor) {
        StaffLoan loan = find(id);
        if (loan.getStatus() != LoanStatus.REQUESTED) {
            throw new IllegalArgumentException("This request has already been decided");
        }
        if (isOwner(loan, actor)) {
            throw new AccessDeniedException("Someone else in finance must decide on your own loan");
        }
        return loan;
    }

    private boolean completeIfRepaid(StaffLoan loan, String actor) {
        if (outstanding(loan).signum() > 0) return false;
        loan.setStatus(LoanStatus.COMPLETED);
        loan.setCompletedAt(Instant.now(clock));
        loan.setUpdatedBy(actor);
        loan.setUpdatedAt(Instant.now(clock));
        notifyStaff(loan, "Your " + loan.getKind().label().toLowerCase(Locale.ROOT) + " #" + loan.getId()
                + " is fully repaid. No more deductions will be made for it.");
        return true;
    }

    private BigDecimal outstanding(StaffLoan loan) {
        return loan.getTotalRepayable().subtract(repayments.totalRepaid(loan)).max(BigDecimal.ZERO);
    }

    /** Equal monthly installments rounded up to the kobo; the last one is smaller if needed. */
    public static BigDecimal installment(BigDecimal total, int months) {
        return total.divide(BigDecimal.valueOf(months), 2, RoundingMode.UP);
    }

    private static boolean activeIn(StandingDeduction d, YearMonth period) {
        return !YearMonth.parse(d.getStartPeriod()).isAfter(period)
                && (d.getEndPeriod() == null || !YearMonth.parse(d.getEndPeriod()).isBefore(period));
    }

    // ---- helpers ----

    private StaffProfile profileOf(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new IllegalArgumentException("You have no staff profile"));
    }

    private StaffLoan find(Long id) {
        return loans.findById(id).orElseThrow(() -> new NoSuchElementException("Loan not found"));
    }

    private static boolean isOwner(StaffLoan loan, User user) {
        User owner = loan.getStaffProfile().getUser();
        return owner != null && Objects.equals(owner.getId(), user.getId());
    }

    private void decide(StaffLoan loan, String comment, User actor) {
        loan.setDecisionComment(blankToNull(comment));
        loan.setDecidedBy(actor.getUsername());
        loan.setDecidedAt(Instant.now(clock));
        touch(loan, actor);
    }

    private void touch(StaffLoan loan, User actor) {
        loan.setUpdatedBy(actor.getUsername());
        loan.setUpdatedAt(Instant.now(clock));
    }

    private void notifyStaff(StaffLoan loan, String message) {
        User u = loan.getStaffProfile().getUser();
        if (u != null) notifications.notify(u, message, "/my-loans");
    }

    private LoanResponse toResponse(StaffLoan l) {
        List<LoanRepayment> paid = l.getId() == null ? List.of() : repayments.findByLoanOrderByPaidOnAscIdAsc(l);
        BigDecimal repaid = paid.stream().map(LoanRepayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal outstanding = l.getStatus() == LoanStatus.ACTIVE || l.getStatus() == LoanStatus.COMPLETED
                ? l.getTotalRepayable().subtract(repaid).max(BigDecimal.ZERO) : BigDecimal.ZERO;
        String end = null;
        if (l.getStatus() == LoanStatus.ACTIVE && l.getStartPeriod() != null && outstanding.signum() > 0) {
            int left = outstanding.divide(l.getInstallment(), 0, RoundingMode.UP).intValue();
            YearMonth next = YearMonth.parse(l.getStartPeriod());
            YearMonth lastPaid = paid.stream().filter(r -> r.getPeriod() != null).map(r -> YearMonth.parse(r.getPeriod()))
                    .max(Comparator.naturalOrder()).orElse(null);
            if (lastPaid != null && !lastPaid.isBefore(next)) next = lastPaid.plusMonths(1);
            end = next.plusMonths(left - 1L).toString();
        }
        StaffProfile p = l.getStaffProfile();
        return new LoanResponse(l.getId(), p.getId(), name(p), p.getStaffNumber(), l.getKind(), l.getKind().label(),
                l.getStatus(), l.getPrincipal(), l.getInterestRate(), l.getTotalRepayable(), l.getMonths(), l.getInstallment(),
                l.getStartPeriod(), end, money(repaid), money(outstanding), l.getPurpose(), l.getDecisionComment(),
                l.getDecidedBy(), l.getDecidedAt(), l.getCreatedAt(),
                paid.stream().map(r -> new RepaymentResponse(r.getId(), r.getAmount(), r.getSource(), r.getPeriod(),
                        r.getPaidOn(), r.getNote(), r.getRecordedBy())).toList());
    }

    private DeductionResponse toResponse(StandingDeduction d) {
        StaffProfile p = d.getStaffProfile();
        YearMonth now = YearMonth.now(clock);
        boolean current = d.getEndPeriod() == null || !YearMonth.parse(d.getEndPeriod()).isBefore(now);
        return new DeductionResponse(d.getId(), p.getId(), name(p), p.getStaffNumber(), d.getName(), d.getMonthlyAmount(),
                d.getStartPeriod(), d.getEndPeriod(), current, d.getNote());
    }

    private static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    static String naira(BigDecimal amount) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.UK);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "₦" + f.format(amount);
    }

    private static String months(int n) {
        return n + (n == 1 ? " month" : " months");
    }

    private static String monthName(YearMonth ym) {
        return ym.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.UK) + " " + ym.getYear();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
