package com.uniservice.unions.service;

import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.loans.repository.StandingDeductionRepository;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.PayComponentRepository;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.unions.entity.StaffUnion;
import com.uniservice.unions.entity.UnionDuesDeduction;
import com.uniservice.unions.entity.UnionDuesRate;
import com.uniservice.unions.entity.UnionMembership;
import com.uniservice.unions.repository.UnionDuesDeductionRepository;
import com.uniservice.unions.repository.UnionDuesRateRepository;
import com.uniservice.unions.repository.UnionMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;

/**
 * Union dues through payroll (check-off). Each run deducts "Union dues – CODE" from members, at the rate in effect for
 * the month, for every month they are a member on its last day. A draft run only shows the line; the deduction is
 * recorded when the run is finalized, and a month already recorded is never deducted again. When dues for the union
 * are already taken by hand (a standing deduction or an active pay component whose name mentions the union or "union"),
 * no automatic line is added, so nobody pays twice; such staff are flagged on the union page instead.
 */
@Service
@RequiredArgsConstructor
public class UnionDuesPayrollService {

    public static final String DUES_REF = "UNION_DUES:";
    static final Set<EmploymentStatus> ON_PAYROLL = EnumSet.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final UnionMembershipRepository memberships;
    private final UnionDuesRateRepository rates;
    private final UnionDuesDeductionRepository deductions;
    private final StandingDeductionRepository standingDeductions;
    private final PayComponentRepository components;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;

    public record PayrollLine(String name, BigDecimal amount, String reference) {}

    /** The dues line for one staff member's payslip in one month, if any. */
    @Transactional(readOnly = true)
    public Optional<PayrollLine> payrollLine(StaffProfile staff, YearMonth period, BigDecimal basic) {
        if (!ON_PAYROLL.contains(staff.getEmploymentStatus())) return Optional.empty();
        UnionMembership m = membershipFor(staff, period).orElse(null);
        if (m == null) return Optional.empty();
        StaffUnion union = m.getUnion();
        if (!union.isActive()) return Optional.empty();
        if (deductions.existsByMembershipAndPeriod(m, period.toString())) return Optional.empty();
        if (manualDeduction(staff, union, period).isPresent()) return Optional.empty();
        UnionDuesRate rate = rateFor(union, period).orElse(null);
        if (rate == null) return Optional.empty();
        BigDecimal amount = dues(rate, basic);
        if (amount.signum() <= 0) return Optional.empty();
        return Optional.of(new PayrollLine("Union dues – " + union.getCode(), amount, DUES_REF + m.getId()));
    }

    /** Records the dues lines of a finalized run. Runs inside the finalizing transaction. */
    @EventListener
    @Transactional
    public void onPayrollFinalized(PayrollRunFinalizedEvent event) {
        PayrollRun run = runs.findById(event.runId()).orElseThrow();
        YearMonth period = YearMonth.parse(event.period());
        Set<String> done = new HashSet<>();
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            for (PayslipLine line : slip.getLines()) {
                String ref = line.getReference();
                if (ref == null || !ref.startsWith(DUES_REF) || !done.add(ref)) continue;
                memberships.findById(Long.valueOf(ref.substring(DUES_REF.length()))).ifPresent(m -> {
                    if (deductions.existsByMembershipAndPeriod(m, event.period())) return;
                    String described = rateFor(m.getUnion(), period).map(UnionDuesPayrollService::describe).orElse(null);
                    UnionDuesDeduction d = UnionDuesDeduction.builder().membership(m).union(m.getUnion())
                            .staffProfile(m.getStaffProfile()).period(event.period()).amount(line.getAmount())
                            .basic(slip.getBasic()).rateDescription(described).payrollRunId(run.getId()).build();
                    d.setCreatedBy(event.finalizedBy());
                    deductions.save(d);
                });
            }
        }
    }

    // ---- shared calculations ----

    /** The membership dues are owed under for a month: a member on its last day. */
    public Optional<UnionMembership> membershipFor(StaffProfile staff, YearMonth period) {
        return memberships.findByStaffProfileOrderByJoinDateDescIdDesc(staff).stream()
                .filter(m -> m.duesOwedFor(period)).findFirst();
    }

    /** The rate in effect for a month: the one with the latest effective month not after it. */
    public Optional<UnionDuesRate> rateFor(StaffUnion union, YearMonth period) {
        return rates.findByUnionOrderByEffectiveFromDesc(union).stream()
                .filter(r -> !YearMonth.parse(r.getEffectiveFrom()).isAfter(period))
                .max(Comparator.comparing((UnionDuesRate r) -> YearMonth.parse(r.getEffectiveFrom())));
    }

    /** Monthly dues: a percentage of monthly basic, or a fixed amount, rounded to the kobo. */
    public static BigDecimal dues(UnionDuesRate rate, BigDecimal monthlyBasic) {
        if (rate.getCalcMode() == CalcMode.FIXED) return rate.getRate().setScale(2, RoundingMode.HALF_UP);
        BigDecimal basic = monthlyBasic == null ? BigDecimal.ZERO : monthlyBasic;
        return basic.multiply(rate.getRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    public static String describe(UnionDuesRate rate) {
        return rate.getCalcMode() == CalcMode.FIXED
                ? "₦" + rate.getRate().setScale(2, RoundingMode.HALF_UP).toPlainString() + " a month"
                : rate.getRate().stripTrailingZeros().toPlainString() + "% of basic";
    }

    /**
     * A deduction for this union already taken by hand in the month: a standing deduction for the staff member, or an
     * active pay component for everyone, whose name mentions "union" or the union's code. Its name, else empty.
     */
    public Optional<String> manualDeduction(StaffProfile staff, StaffUnion union, YearMonth period) {
        for (StandingDeduction d : standingDeductions.findByStaffProfileOrderByStartPeriodDesc(staff)) {
            if (activeIn(d, period) && mentionsUnion(d.getName(), union)) {
                return Optional.of("standing deduction \"" + d.getName() + "\"");
            }
        }
        for (PayComponent c : components.findByActiveTrueOrderByIdAsc()) {
            if (c.getComponentType() == ComponentType.DEDUCTION && mentionsUnion(c.getName(), union)) {
                return Optional.of("pay component \"" + c.getName() + "\"");
            }
        }
        return Optional.empty();
    }

    static boolean mentionsUnion(String name, StaffUnion union) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("union")) return true;
        String code = union.getCode() == null ? "" : union.getCode().toLowerCase(Locale.ROOT);
        return !code.isEmpty() && Arrays.asList(n.split("[^a-z0-9]+")).contains(code);
    }

    private static boolean activeIn(StandingDeduction d, YearMonth period) {
        return !YearMonth.parse(d.getStartPeriod()).isAfter(period)
                && (d.getEndPeriod() == null || !YearMonth.parse(d.getEndPeriod()).isBefore(period));
    }

    /** The first month from {@code from} whose payroll is not finalized yet. */
    public YearMonth firstOpenPeriod(YearMonth from) {
        YearMonth p = from;
        while (runs.findByPeriod(p.toString()).filter(r -> r.getStatus() == RunStatus.FINALIZED).isPresent()) p = p.plusMonths(1);
        return p;
    }
}
