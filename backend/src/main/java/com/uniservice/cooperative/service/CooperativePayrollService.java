package com.uniservice.cooperative.service;

import com.uniservice.cooperative.entity.*;
import com.uniservice.cooperative.repository.*;
import com.uniservice.loans.entity.RepaymentSource;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayslipLine;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Cooperative deductions through payroll: monthly savings, the entrance fee (once) and cooperative loan repayments.
 * A draft run only shows the lines; they are recorded on the statement when the run is finalized, and a month that
 * is already recorded is never deducted again. Staff who have left are never deducted; staff on salary hold are left
 * out of the run by payroll itself, so nothing is deducted or recorded for them either.
 */
@Service
@RequiredArgsConstructor
public class CooperativePayrollService {

    public static final String SAVINGS_REF = "COOP_SAV:";
    public static final String FEE_REF = "COOP_FEE:";
    public static final String LOAN_REF = "COOP_LOAN:";
    static final Set<EmploymentStatus> ON_PAYROLL = EnumSet.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);

    private final CooperativeMembershipRepository memberships;
    private final CooperativeRequestRepository requests;
    private final LedgerEntryRepository ledger;
    private final CooperativeLoanRepository loans;
    private final CoopLoanRepaymentRepository repayments;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final NotificationService notifications;
    private final Clock clock;

    public record PayrollLine(String name, BigDecimal amount, String reference) {}

    /** The cooperative lines for one staff member's payslip in one month. */
    @Transactional(readOnly = true)
    public List<PayrollLine> payrollLines(StaffProfile staff, YearMonth period) {
        if (!ON_PAYROLL.contains(staff.getEmploymentStatus())) return List.of();
        List<PayrollLine> out = new ArrayList<>();
        for (CooperativeMembership m : memberships.findByStaffProfileAndStatus(staff, MembershipStatus.ACTIVE)) {
            if (m.getStartPeriod() == null || YearMonth.parse(m.getStartPeriod()).isAfter(period)) continue;
            String society = m.getSociety().getName();
            BigDecimal fee = m.getSociety().getEntranceFee();
            if (fee != null && fee.signum() > 0 && !ledger.existsByMembershipAndEntryType(m, EntryType.ENTRANCE_FEE)) {
                out.add(new PayrollLine("Cooperative entrance fee – " + society, fee, FEE_REF + m.getId()));
            }
            if (!ledger.existsByMembershipAndEntryTypeAndPeriod(m, EntryType.SAVINGS, period.toString())) {
                BigDecimal amount = monthlyAmountFor(m, period);
                if (amount.signum() > 0) out.add(new PayrollLine("Cooperative savings – " + society, amount, SAVINGS_REF + m.getId()));
            }
            for (CooperativeLoan loan : loans.findByMembershipAndStatusIn(m, List.of(CoopLoanStatus.ACTIVE))) {
                if (loan.getStartPeriod() == null || YearMonth.parse(loan.getStartPeriod()).isAfter(period)) continue;
                if (repayments.existsByLoanAndPeriod(loan, period.toString())) continue;
                BigDecimal due = loan.getInstallment().min(outstanding(loan));
                if (due.signum() > 0) out.add(new PayrollLine("Cooperative loan #" + loan.getId() + " – " + society, due, LOAN_REF + loan.getId()));
            }
        }
        return out;
    }

    /** Records the cooperative lines of a finalized run. Runs inside the finalizing transaction. */
    @EventListener
    @Transactional
    public void onPayrollFinalized(PayrollRunFinalizedEvent event) {
        PayrollRun run = runs.findById(event.runId()).orElseThrow();
        LocalDate date = YearMonth.parse(event.period()).atEndOfMonth();
        Set<String> done = new HashSet<>();
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            for (PayslipLine line : slip.getLines()) {
                String ref = line.getReference();
                if (ref == null || !ref.startsWith("COOP_") || !done.add(ref)) continue;
                if (ref.startsWith(SAVINGS_REF)) {
                    memberships.findById(id(ref, SAVINGS_REF)).ifPresent(m -> {
                        if (ledger.existsByMembershipAndEntryTypeAndPeriod(m, EntryType.SAVINGS, event.period())) return;
                        ledger.save(entry(m, EntryType.SAVINGS, event.period(), date, line.getAmount(), run.getId(),
                                "Payroll " + event.period(), event.finalizedBy()));
                    });
                } else if (ref.startsWith(FEE_REF)) {
                    memberships.findById(id(ref, FEE_REF)).ifPresent(m -> {
                        if (ledger.existsByMembershipAndEntryType(m, EntryType.ENTRANCE_FEE)) return;
                        ledger.save(entry(m, EntryType.ENTRANCE_FEE, event.period(), date, line.getAmount(), run.getId(),
                                "Entrance fee, payroll " + event.period(), event.finalizedBy()));
                    });
                } else if (ref.startsWith(LOAN_REF)) {
                    loans.findById(id(ref, LOAN_REF)).ifPresent(loan -> recordRepayment(loan, line.getAmount(), event, run, date));
                }
            }
        }
    }

    private void recordRepayment(CooperativeLoan loan, BigDecimal lineAmount, PayrollRunFinalizedEvent event, PayrollRun run, LocalDate date) {
        if (loan.getStatus() != CoopLoanStatus.ACTIVE || repayments.existsByLoanAndPeriod(loan, event.period())) return;
        BigDecimal amount = lineAmount.min(outstanding(loan));
        if (amount.signum() <= 0) return;
        repayments.save(CoopLoanRepayment.builder().loan(loan).amount(amount).source(RepaymentSource.PAYROLL)
                .period(event.period()).paidOn(date).payrollRunId(run.getId()).note("Payroll " + event.period())
                .recordedBy(event.finalizedBy()).build());
        if (outstanding(loan).signum() <= 0) {
            loan.setStatus(CoopLoanStatus.COMPLETED);
            loan.setCompletedAt(Instant.now(clock));
            loan.setUpdatedBy(event.finalizedBy());
            loan.setUpdatedAt(Instant.now(clock));
            loans.save(loan);
            var user = loan.getMembership().getStaffProfile().getUser();
            if (user != null) {
                notifications.notify(user, "Your cooperative loan #" + loan.getId() + " from " + loan.getMembership().getSociety().getName()
                        + " is fully repaid. No more deductions will be made for it.", "/my-cooperative");
            }
        }
    }

    // ---- shared calculations ----

    /** The monthly savings for a month: the latest approved change in effect by then, else the amount chosen on joining. */
    public BigDecimal monthlyAmountFor(CooperativeMembership m, YearMonth period) {
        return requests.findByMembershipAndKindAndStatus(m, RequestKind.CHANGE_AMOUNT, RequestStatus.APPROVED).stream()
                .filter(r -> r.getEffectivePeriod() != null && !YearMonth.parse(r.getEffectivePeriod()).isAfter(period))
                .max(Comparator.comparing((CooperativeRequest r) -> YearMonth.parse(r.getEffectivePeriod()))
                        .thenComparing(CooperativeRequest::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(CooperativeRequest::getAmount).orElse(m.getMonthlyAmount());
    }

    /** Savings minus withdrawals. The entrance fee is not savings. */
    public BigDecimal balance(CooperativeMembership m) {
        return balance(ledger.findByMembershipOrderByEntryDateAscIdAsc(m));
    }

    static BigDecimal balance(List<LedgerEntry> entries) {
        BigDecimal b = BigDecimal.ZERO;
        for (LedgerEntry e : entries) b = b.add(signed(e));
        return b;
    }

    static BigDecimal signed(LedgerEntry e) {
        return switch (e.getEntryType()) {
            case SAVINGS -> e.getAmount();
            case WITHDRAWAL -> e.getAmount().negate();
            case ENTRANCE_FEE -> BigDecimal.ZERO;
        };
    }

    public BigDecimal outstanding(CooperativeLoan loan) {
        BigDecimal repaid = repayments.findByLoanOrderByPaidOnAscIdAsc(loan).stream()
                .map(CoopLoanRepayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return loan.getTotalRepayable().subtract(repaid).max(BigDecimal.ZERO);
    }

    /** The first month from {@code from} whose payroll is not finalized yet. */
    public YearMonth firstOpenPeriod(YearMonth from) {
        YearMonth p = from;
        while (runs.findByPeriod(p.toString()).filter(r -> r.getStatus() == RunStatus.FINALIZED).isPresent()) p = p.plusMonths(1);
        return p;
    }

    private static LedgerEntry entry(CooperativeMembership m, EntryType type, String period, LocalDate date, BigDecimal amount,
                                     Long runId, String note, String by) {
        LedgerEntry e = LedgerEntry.builder().membership(m).entryType(type).period(period).entryDate(date).amount(amount)
                .payrollRunId(runId).note(note).build();
        e.setCreatedBy(by);
        return e;
    }

    private static Long id(String ref, String prefix) {
        return Long.valueOf(ref.substring(prefix.length()));
    }
}
