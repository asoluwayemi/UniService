package com.uniservice.overtime.service;

import com.uniservice.auth.entity.User;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.overtime.dto.OvertimeDtos.*;
import com.uniservice.overtime.entity.*;
import com.uniservice.overtime.repository.OvertimeClaimRepository;
import com.uniservice.overtime.repository.OvertimeSettingsRepository;
import com.uniservice.payroll.entity.PayrollRun;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.PayslipLine;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.payroll.service.PayrollRunFinalizedEvent;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Overtime claims: non-academic staff claim extra hours, the head of their unit decides, and approved claims are
 * paid once, in the next payroll run, as "Overtime" earnings lines.
 */
@Service
@RequiredArgsConstructor
public class OvertimeService {

    /** Tag on the payslip line, e.g. OVERTIME:12, so the claim can be marked paid when the run is finalized. */
    public static final String REF = "OVERTIME:";
    /** How far back work can be claimed. */
    static final int MAX_AGE_DAYS = 90;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);
    private static final BigDecimal MIN_HOURS = new BigDecimal("0.25");
    private static final BigDecimal MAX_HOURS = BigDecimal.valueOf(24);
    private static final Set<OvertimeStatus> COUNTED = EnumSet.of(OvertimeStatus.PENDING, OvertimeStatus.APPROVED, OvertimeStatus.PAID);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final OvertimeClaimRepository claims;
    private final OvertimeSettingsRepository settingsRepo;
    private final StaffProfileRepository staffProfiles;
    private final SalaryScaleRepository scales;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final NotificationService notifications;
    private final Clock clock;
    private final WorkCalendar workCalendar;

    // ---- pay ----

    /** Monthly basic pay exactly as payroll works it out: the annual basic of the grade and step, divided by 12. */
    public Optional<BigDecimal> monthlyBasic(StaffProfile staff) {
        if (staff.getGradeLevel() == null || staff.getGradeStep() == null) return Optional.empty();
        return scales.findByGradeLevelAndGradeStep(staff.getGradeLevel(), staff.getGradeStep())
                .map(s -> s.getAnnualBasic().divide(TWELVE, 2, RoundingMode.HALF_UP));
    }

    public static BigDecimal hourlyBasic(BigDecimal monthlyBasic, OvertimeSettings s) {
        return monthlyBasic.divide(s.getStandardMonthlyHours(), 2, RoundingMode.HALF_UP);
    }

    /** hours × hourly basic × the multiplier for the kind of day, worked out unrounded and rounded once to the kobo. */
    public static BigDecimal amount(BigDecimal monthlyBasic, BigDecimal hours, OvertimeDayType type, OvertimeSettings s) {
        return monthlyBasic.multiply(hours).multiply(s.multiplierFor(type))
                .divide(s.getStandardMonthlyHours(), 2, RoundingMode.HALF_UP);
    }

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyOvertime mine(User user) {
        OvertimeSettings s = settings();
        StaffProfile p = staffProfiles.findByUser(user).orElse(null);
        if (p == null) return new MyOvertime(false, null, toResponse(s), BigDecimal.ZERO, List.of());
        YearMonth month = YearMonth.now(clock);
        BigDecimal used = hoursIn(p, month, null);
        BigDecimal basic = monthlyBasic(p).orElse(null);
        Map<Long, Optional<BigDecimal>> basics = new HashMap<>();
        basics.put(p.getId(), Optional.ofNullable(basic));
        List<ClaimResponse> list = claims.findByStaffProfileOrderByWorkDateDescIdDesc(p).stream()
                .map(c -> toResponse(c, s, basics)).toList();
        return new MyOvertime(eligible(p), basic == null ? null : hourlyBasic(basic, s), toResponse(s), used, list);
    }

    @Transactional
    public ClaimResponse create(ClaimRequest r, User user) {
        StaffProfile p = staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You have no staff record yet. Ask HR to create one."));
        if (p.getCategory() != StaffCategory.NON_ACADEMIC) {
            throw new IllegalArgumentException("Overtime can only be claimed by non-academic staff");
        }
        if (!eligible(p)) throw new IllegalArgumentException("Only serving staff can claim overtime");
        LocalDate today = LocalDate.now(clock);
        if (r.workDate().isAfter(today)) throw new IllegalArgumentException("You can only claim overtime you have already worked");
        if (r.workDate().isBefore(today.minusDays(MAX_AGE_DAYS))) {
            throw new IllegalArgumentException("Overtime must be claimed within " + MAX_AGE_DAYS + " days of the work");
        }
        BigDecimal hours = hoursOf(r);
        // A public holiday on the work calendar gets the holiday rate on its own; the tick only overrides (an unlisted day).
        boolean holiday = r.publicHoliday() || workCalendar.publicHolidayOn(r.workDate(), p.getOrgUnit()).isPresent();
        OvertimeDayType type = holiday ? OvertimeDayType.PUBLIC_HOLIDAY : isWeekend(r.workDate())
                ? OvertimeDayType.WEEKEND : OvertimeDayType.WEEKDAY;

        List<OvertimeClaim> sameMonth = claims.findByStaffProfileAndWorkDateBetween(p,
                YearMonth.from(r.workDate()).atDay(1), YearMonth.from(r.workDate()).atEndOfMonth());
        if (r.startTime() != null) {
            for (OvertimeClaim other : sameMonth) {
                if (COUNTED.contains(other.getStatus()) && other.getWorkDate().equals(r.workDate())
                        && other.getStartTime() != null && overlaps(r.startTime(), r.endTime(), other.getStartTime(), other.getEndTime())) {
                    throw new IllegalArgumentException("You already claimed overtime for part of this time on " + DAY.format(r.workDate()));
                }
            }
        }
        checkCap(YearMonth.from(r.workDate()), hours, sameMonth, COUNTED, null);

        OvertimeClaim claim = OvertimeClaim.builder().staffProfile(p).workDate(r.workDate()).startTime(r.startTime())
                .endTime(r.endTime()).hours(hours).dayType(type).reason(r.reason().trim()).build();
        claim.setCreatedBy(user.getUsername());
        claim.setUpdatedBy(user.getUsername());
        OvertimeClaim saved = claims.save(claim);
        approverFor(p).ifPresent(head -> notifications.notify(head, "An overtime claim from " + name(user)
                + " for " + DAY.format(r.workDate()) + " awaits your decision", "/overtime/approvals"));
        return toResponse(saved, settings(), new HashMap<>());
    }

    @Transactional
    public ClaimResponse withdraw(Long id, User user) {
        OvertimeClaim c = find(id);
        if (!c.getStaffProfile().getUser().getId().equals(user.getId())) throw new AccessDeniedException("This claim is not yours");
        if (c.getStatus() != OvertimeStatus.PENDING) throw new IllegalArgumentException("Only a claim waiting for a decision can be withdrawn");
        c.setStatus(OvertimeStatus.WITHDRAWN);
        c.setUpdatedBy(user.getUsername());
        c.setUpdatedAt(Instant.now(clock));
        return toResponse(claims.save(c), settings(), new HashMap<>());
    }

    // ---- head of unit ----

    @Transactional(readOnly = true)
    public List<ClaimResponse> awaitingDecision(User reviewer) {
        OvertimeSettings s = settings();
        Map<Long, Optional<BigDecimal>> basics = new HashMap<>();
        return claims.findByStatusOrderByWorkDateAscIdAsc(OvertimeStatus.PENDING).stream()
                .filter(c -> canDecide(c, reviewer)).map(c -> toResponse(c, s, basics)).toList();
    }

    @Transactional(readOnly = true)
    public int countAwaitingDecision(User reviewer) {
        return (int) claims.findByStatusOrderByWorkDateAscIdAsc(OvertimeStatus.PENDING).stream()
                .filter(c -> canDecide(c, reviewer)).count();
    }

    @Transactional
    public ClaimResponse approve(Long id, DecisionRequest body, User reviewer) {
        OvertimeClaim c = decidable(id, reviewer);
        YearMonth month = YearMonth.from(c.getWorkDate());
        List<OvertimeClaim> sameMonth = claims.findByStaffProfileAndWorkDateBetween(c.getStaffProfile(), month.atDay(1), month.atEndOfMonth());
        checkCap(month, c.getHours(), sameMonth, EnumSet.of(OvertimeStatus.APPROVED, OvertimeStatus.PAID), c.getId());
        decide(c, OvertimeStatus.APPROVED, body == null ? null : blankToNull(body.comment()), reviewer);
        notifications.notify(c.getStaffProfile().getUser(), "Your overtime claim for " + DAY.format(c.getWorkDate())
                + " was approved. It will be paid with the next payroll.", "/my-overtime");
        return toResponse(claims.save(c), settings(), new HashMap<>());
    }

    @Transactional
    public ClaimResponse reject(Long id, RejectRequest body, User reviewer) {
        OvertimeClaim c = decidable(id, reviewer);
        decide(c, OvertimeStatus.REJECTED, body.reason().trim(), reviewer);
        notifications.notify(c.getStaffProfile().getUser(), "Your overtime claim for " + DAY.format(c.getWorkDate())
                + " was not approved: " + body.reason().trim(), "/my-overtime");
        return toResponse(claims.save(c), settings(), new HashMap<>());
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<ClaimResponse> list(OvertimeStatus status, String period) {
        OvertimeSettings s = settings();
        Map<Long, Optional<BigDecimal>> basics = new HashMap<>();
        List<OvertimeClaim> found;
        if (period != null && !period.isBlank()) {
            YearMonth m = month(period);
            found = claims.findByWorkDateBetweenOrderByWorkDateDescIdDesc(m.atDay(1), m.atEndOfMonth());
            if (status != null) found = found.stream().filter(c -> c.getStatus() == status).toList();
        } else {
            found = claims.findByStatusInOrderByWorkDateDescIdDesc(status == null ? EnumSet.allOf(OvertimeStatus.class) : EnumSet.of(status));
        }
        return found.stream().map(c -> toResponse(c, s, basics)).toList();
    }

    @Transactional(readOnly = true)
    public Settings getSettings() { return toResponse(settings()); }

    @Transactional
    public Settings updateSettings(SettingsRequest r, User actor) {
        OvertimeSettings s = settingsRepo.findFirstByOrderByIdAsc().orElseGet(() -> {
            OvertimeSettings fresh = defaults();
            fresh.setCreatedBy(actor.getUsername());
            return fresh;
        });
        s.setWeekdayMultiplier(r.weekdayMultiplier().setScale(2, RoundingMode.HALF_UP));
        s.setWeekendMultiplier(r.weekendMultiplier().setScale(2, RoundingMode.HALF_UP));
        s.setHolidayMultiplier(r.holidayMultiplier().setScale(2, RoundingMode.HALF_UP));
        s.setMonthlyCapHours(r.monthlyCapHours().setScale(2, RoundingMode.HALF_UP));
        s.setStandardMonthlyHours(r.standardMonthlyHours().setScale(2, RoundingMode.HALF_UP));
        s.setUpdatedBy(actor.getUsername());
        s.setUpdatedAt(Instant.now(clock));
        return toResponse(settingsRepo.save(s));
    }

    /** Hours and pay per unit for the work done in one month. */
    @Transactional(readOnly = true)
    public MonthlyTotals totals(String period) {
        YearMonth m = month(period);
        OvertimeSettings s = settings();
        Map<Long, Optional<BigDecimal>> basics = new HashMap<>();
        Map<Long, Acc> byUnit = new LinkedHashMap<>();
        for (OvertimeClaim c : claims.findByWorkDateBetweenOrderByWorkDateDescIdDesc(m.atDay(1), m.atEndOfMonth())) {
            if (!COUNTED.contains(c.getStatus())) continue;
            OrgUnit unit = c.getStaffProfile().getOrgUnit();
            Acc acc = byUnit.computeIfAbsent(unit == null ? -1L : unit.getId(), k -> new Acc(unit));
            acc.claims++;
            switch (c.getStatus()) {
                case PENDING -> acc.pending = acc.pending.add(c.getHours());
                case APPROVED -> {
                    acc.approved = acc.approved.add(c.getHours());
                    BigDecimal est = estimate(c, s, basics);
                    if (est != null) acc.estimate = acc.estimate.add(est);
                }
                case PAID -> {
                    acc.paidHours = acc.paidHours.add(c.getHours());
                    acc.paid = acc.paid.add(c.getPaidAmount());
                }
                default -> { }
            }
        }
        List<UnitTotal> units = byUnit.values().stream()
                .map(a -> new UnitTotal(a.unit == null ? null : a.unit.getId(), a.unit == null ? "No unit" : a.unit.getName(),
                        a.claims, a.pending, a.approved, a.paidHours, a.paid, a.estimate))
                .sorted(Comparator.comparing(UnitTotal::unitName)).toList();
        BigDecimal hours = units.stream().map(u -> u.approvedHours().add(u.paidHours())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = units.stream().map(UnitTotal::paidAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MonthlyTotals(m.toString(), units, hours, paid);
    }

    private static final class Acc {
        final OrgUnit unit;
        int claims;
        BigDecimal pending = BigDecimal.ZERO, approved = BigDecimal.ZERO, paidHours = BigDecimal.ZERO,
                paid = BigDecimal.ZERO, estimate = BigDecimal.ZERO;
        Acc(OrgUnit unit) { this.unit = unit; }
    }

    // ---- payroll ----

    /**
     * Earnings lines for the approved, unpaid claims for work up to the end of the payroll month, priced with the
     * monthly basic pay payroll has just worked out for this payslip.
     */
    @Transactional(readOnly = true)
    public List<PayrollLine> payrollLines(StaffProfile staff, YearMonth period, BigDecimal monthlyBasic) {
        List<OvertimeClaim> due = claims.findByStaffProfileAndStatusAndWorkDateLessThanEqualOrderByWorkDateAscIdAsc(
                staff, OvertimeStatus.APPROVED, period.atEndOfMonth());
        if (due.isEmpty()) return List.of();
        OvertimeSettings s = settings();
        return due.stream().map(c -> new PayrollLine("Overtime " + DAY.format(c.getWorkDate()) + " (" + c.getHours().stripTrailingZeros().toPlainString() + " h)",
                amount(monthlyBasic, c.getHours(), c.getDayType(), s), REF + c.getId())).toList();
    }

    public record PayrollLine(String name, BigDecimal amount, String reference) {}

    /**
     * Marks the claims on a finalized run's payslips as paid in that run. A claim already paid in another run stops
     * the finalization (this runs inside its transaction), so no claim is ever paid twice.
     */
    @EventListener
    @Transactional
    public void onPayrollFinalized(PayrollRunFinalizedEvent event) {
        PayrollRun run = runs.findById(event.runId()).orElseThrow();
        Instant now = Instant.now(clock);
        for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
            for (PayslipLine line : slip.getLines()) {
                if (line.getReference() == null || !line.getReference().startsWith(REF)) continue;
                Long claimId = Long.valueOf(line.getReference().substring(REF.length()));
                OvertimeClaim c = claims.findById(claimId).orElse(null);
                if (c == null) continue;
                if (c.getStatus() == OvertimeStatus.PAID) {
                    if (c.getPayrollRun() != null && c.getPayrollRun().getId().equals(run.getId())) continue;
                    throw new IllegalArgumentException("Overtime claim #" + c.getId() + " was already paid in the "
                            + c.getPaidPeriod() + " payroll. Generate the " + run.getPeriod() + " run again before finalizing it.");
                }
                if (c.getStatus() != OvertimeStatus.APPROVED) {
                    throw new IllegalArgumentException("Overtime claim #" + c.getId() + " is no longer approved. Generate the "
                            + run.getPeriod() + " run again before finalizing it.");
                }
                c.setStatus(OvertimeStatus.PAID);
                c.setPayrollRun(run);
                c.setPayslip(slip);
                c.setPaidPeriod(run.getPeriod());
                c.setPaidAmount(line.getAmount());
                c.setPaidAt(now);
                c.setUpdatedBy(event.finalizedBy());
                c.setUpdatedAt(now);
                claims.save(c);
            }
        }
    }

    // ---- rules ----

    /** From the start and end time when given (an end before the start runs past midnight), else the hours typed. */
    static BigDecimal hoursOf(ClaimRequest r) {
        BigDecimal hours;
        if (r.startTime() != null || r.endTime() != null) {
            if (r.startTime() == null || r.endTime() == null) throw new IllegalArgumentException("Give both a start and an end time");
            if (r.startTime().equals(r.endTime())) throw new IllegalArgumentException("The end time must differ from the start time");
            long minutes = Duration.between(r.startTime(), r.endTime()).toMinutes();
            if (minutes < 0) minutes += 24 * 60;
            hours = BigDecimal.valueOf(minutes).divide(MINUTES_PER_HOUR, 2, RoundingMode.HALF_UP);
        } else if (r.hours() != null) {
            hours = r.hours().setScale(2, RoundingMode.HALF_UP);
        } else {
            throw new IllegalArgumentException("Give a start and end time, or the number of hours");
        }
        if (hours.compareTo(MIN_HOURS) < 0) throw new IllegalArgumentException("Claim at least 15 minutes");
        if (hours.compareTo(MAX_HOURS) > 0) throw new IllegalArgumentException("A claim cannot be longer than 24 hours");
        return hours;
    }

    private void checkCap(YearMonth month, BigDecimal hours, List<OvertimeClaim> sameMonth, Set<OvertimeStatus> counted, Long exclude) {
        BigDecimal cap = settings().getMonthlyCapHours();
        BigDecimal already = sameMonth.stream().filter(c -> counted.contains(c.getStatus()) && !c.getId().equals(exclude))
                .map(OvertimeClaim::getHours).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = already.add(hours);
        if (total.compareTo(cap) > 0) {
            throw new IllegalArgumentException("This would bring overtime for " + MONTH.format(month) + " to "
                    + plain(total) + " hours. The monthly limit is " + plain(cap) + " hours (" + plain(already) + " already claimed).");
        }
    }

    private BigDecimal hoursIn(StaffProfile p, YearMonth month, Long exclude) {
        return claims.findByStaffProfileAndWorkDateBetween(p, month.atDay(1), month.atEndOfMonth()).stream()
                .filter(c -> COUNTED.contains(c.getStatus()) && !c.getId().equals(exclude))
                .map(OvertimeClaim::getHours).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private OvertimeClaim decidable(Long id, User reviewer) {
        OvertimeClaim c = find(id);
        if (c.getStatus() != OvertimeStatus.PENDING) throw new IllegalArgumentException("This claim has already been decided or withdrawn");
        if (!canDecide(c, reviewer)) throw new AccessDeniedException("Only the head of the claimant's unit can decide this claim");
        return c;
    }

    private void decide(OvertimeClaim c, OvertimeStatus outcome, String comment, User reviewer) {
        c.setStatus(outcome);
        c.setDecidedBy(reviewer);
        c.setDecisionComment(comment);
        c.setDecidedAt(Instant.now(clock));
        c.setUpdatedBy(reviewer.getUsername());
        c.setUpdatedAt(Instant.now(clock));
    }

    /** The head of the claimant's unit (or the nearest unit above with a head); payroll staff when there is none. */
    boolean canDecide(OvertimeClaim c, User reviewer) {
        if (c.getStaffProfile().getUser().getId().equals(reviewer.getId())) return false;
        return approverFor(c.getStaffProfile()).map(head -> head.getId().equals(reviewer.getId()))
                .orElseGet(() -> hasAuthority(reviewer, "PAYROLL_MANAGE"));
    }

    /** Found the same way as for leave requests. */
    private Optional<User> approverFor(StaffProfile profile) {
        OrgUnit unit = profile.getOrgUnit();
        while (unit != null) {
            User head = unit.getHead();
            if (head != null && !head.getId().equals(profile.getUser().getId())) return Optional.of(head);
            unit = unit.getParent();
        }
        return Optional.empty();
    }

    private static boolean hasAuthority(User user, String authority) {
        return user.getRoles().stream().flatMap(r -> r.getPermissions().stream()).anyMatch(p -> p.getName().equals(authority));
    }

    private static boolean eligible(StaffProfile p) {
        return p.getCategory() == StaffCategory.NON_ACADEMIC
                && (p.getEmploymentStatus() == EmploymentStatus.ACTIVE || p.getEmploymentStatus() == EmploymentStatus.ON_LEAVE);
    }

    private static boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private static boolean overlaps(LocalTime aStart, LocalTime aEnd, LocalTime bStart, LocalTime bEnd) {
        int as = aStart.toSecondOfDay() / 60, ae = minutesEnd(aStart, aEnd), bs = bStart.toSecondOfDay() / 60, be = minutesEnd(bStart, bEnd);
        return as < be && bs < ae;
    }

    private static int minutesEnd(LocalTime start, LocalTime end) {
        int e = end.toSecondOfDay() / 60;
        return e <= start.toSecondOfDay() / 60 ? e + 24 * 60 : e;
    }

    OvertimeSettings settings() {
        return settingsRepo.findFirstByOrderByIdAsc().orElseGet(OvertimeService::defaults);
    }

    static OvertimeSettings defaults() {
        return OvertimeSettings.builder().weekdayMultiplier(new BigDecimal("1.50")).weekendMultiplier(new BigDecimal("2.00"))
                .holidayMultiplier(new BigDecimal("2.00")).monthlyCapHours(new BigDecimal("40.00"))
                .standardMonthlyHours(new BigDecimal("176.00")).build();
    }

    private OvertimeClaim find(Long id) {
        return claims.findById(id).orElseThrow(() -> new NoSuchElementException("Overtime claim not found"));
    }

    private static YearMonth month(String period) {
        try {
            return YearMonth.parse(period);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Give the month as yyyy-MM");
        }
    }

    private static String name(User u) { return u.getFirstName() + " " + u.getLastName(); }

    private static String plain(BigDecimal v) { return v.stripTrailingZeros().toPlainString(); }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    // ---- mapping ----

    private BigDecimal estimate(OvertimeClaim c, OvertimeSettings s, Map<Long, Optional<BigDecimal>> basics) {
        StaffProfile p = c.getStaffProfile();
        return basics.computeIfAbsent(p.getId(), k -> monthlyBasic(p))
                .map(b -> amount(b, c.getHours(), c.getDayType(), s)).orElse(null);
    }

    private ClaimResponse toResponse(OvertimeClaim c, OvertimeSettings s, Map<Long, Optional<BigDecimal>> basics) {
        StaffProfile p = c.getStaffProfile();
        User u = p.getUser();
        boolean open = c.getStatus() == OvertimeStatus.PENDING || c.getStatus() == OvertimeStatus.APPROVED;
        return new ClaimResponse(c.getId(), p.getId(), name(u), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), c.getWorkDate(), c.getStartTime(), c.getEndTime(),
                c.getHours(), c.getDayType(), c.getReason(), c.getStatus(), s.multiplierFor(c.getDayType()),
                open ? estimate(c, s, basics) : null, c.getDecidedBy() == null ? null : name(c.getDecidedBy()),
                c.getDecisionComment(), c.getDecidedAt(), c.getPaidAmount(), c.getPaidPeriod(),
                c.getPayslip() == null ? null : c.getPayslip().getId(), c.getCreatedAt());
    }

    private static Settings toResponse(OvertimeSettings s) {
        return new Settings(s.getWeekdayMultiplier(), s.getWeekendMultiplier(), s.getHolidayMultiplier(),
                s.getMonthlyCapHours(), s.getStandardMonthlyHours(), s.getUpdatedBy(), s.getUpdatedAt());
    }
}
