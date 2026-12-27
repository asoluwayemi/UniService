package com.uniservice.unions.service;

import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.payroll.entity.*;
import com.uniservice.payroll.repository.PayrollRunRepository;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.unions.dto.UnionDtos.*;
import com.uniservice.unions.entity.*;
import com.uniservice.unions.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

/**
 * Staff unions: the unions and their dues rates (with history), membership (one union at a time, checked against the
 * staff category), each member's dues history, and the monthly remittance report for paying the unions. Deductions
 * through payroll live in {@link UnionDuesPayrollService}.
 */
@Service
@RequiredArgsConstructor
public class UnionService {

    private static final String MY_LINK = "/my-union";
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

    private final StaffUnionRepository unions;
    private final UnionDuesRateRepository rates;
    private final UnionMembershipRepository memberships;
    private final UnionDuesDeductionRepository deductions;
    private final StaffProfileRepository staffProfiles;
    private final SalaryScaleRepository scales;
    private final PayrollRunRepository runs;
    private final PayslipRepository payslips;
    private final NotificationService notifications;
    private final UnionDuesPayrollService payroll;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyUnion mine(User user) {
        StaffProfile me = staffProfiles.findByUser(user).orElse(null);
        if (me == null) return new MyUnion(null, null, List.of(), List.of(), BigDecimal.ZERO, List.of());
        List<UnionMembership> all = memberships.findByStaffProfileOrderByJoinDateDescIdDesc(me);
        MembershipResponse current = all.stream().filter(UnionMembership::isCurrent).findFirst().map(this::toResponse).orElse(null);
        List<DeductionResponse> history = deductions.findByStaffProfileOrderByPeriodDescIdDesc(me).stream().map(this::toResponse).toList();
        BigDecimal total = history.stream().map(DeductionResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        YearMonth now = YearMonth.now(clock);
        List<UnionOption> canJoin = current != null ? List.of() : unions.findAllByOrderByCodeAsc().stream()
                .filter(u -> u.isActive() && u.covers(me.getCategory()))
                .map(u -> new UnionOption(u.getId(), u.getCode(), u.getName(),
                        payroll.rateFor(u, now).map(UnionDuesPayrollService::describe).orElse(null)))
                .toList();
        return new MyUnion(me.getCategory(), current, all.stream().map(this::toResponse).toList(), history, money(total), canJoin);
    }

    @Transactional
    public MembershipResponse join(JoinRequest in, User user) {
        StaffProfile me = profileOf(user);
        UnionMembership m = enrol(me, union(in.unionId()), LocalDate.now(clock), null, user);
        return toResponse(m);
    }

    @Transactional
    public MembershipResponse leave(LeaveRequest in, User user) {
        StaffProfile me = profileOf(user);
        UnionMembership m = memberships.findCurrent(me).orElseThrow(() -> new IllegalArgumentException("You are not a member of a union"));
        end(m, LocalDate.now(clock), blankToNull(in == null ? null : in.reason()), user);
        return toResponse(m);
    }

    // ---- officer: unions and rates ----

    @Transactional(readOnly = true)
    public List<UnionResponse> listUnions() {
        return unions.findAllByOrderByCodeAsc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public UnionResponse createUnion(UnionRequest in, User actor) {
        String code = in.code().trim().toUpperCase(Locale.ROOT);
        if (unions.existsByCodeIgnoreCase(code)) throw new IllegalArgumentException("A union with the code " + code + " already exists");
        StaffUnion u = StaffUnion.builder().code(code).build();
        apply(u, in);
        u.setCreatedBy(actor.getUsername());
        u.setUpdatedBy(actor.getUsername());
        return toResponse(unions.save(u));
    }

    @Transactional
    public UnionResponse updateUnion(Long id, UnionRequest in, User actor) {
        StaffUnion u = union(id);
        String code = in.code().trim().toUpperCase(Locale.ROOT);
        if (!code.equalsIgnoreCase(u.getCode()) && unions.existsByCodeIgnoreCase(code)) {
            throw new IllegalArgumentException("A union with the code " + code + " already exists");
        }
        u.setCode(code);
        apply(u, in);
        u.setUpdatedBy(actor.getUsername());
        u.setUpdatedAt(Instant.now(clock));
        return toResponse(unions.save(u));
    }

    private static void apply(StaffUnion u, UnionRequest in) {
        u.setName(in.name().trim());
        u.setCoveredCategories(in.categories().isEmpty() ? EnumSet.noneOf(StaffCategory.class) : EnumSet.copyOf(in.categories()));
        u.setRemittanceDetails(blankToNull(in.remittanceDetails()));
        u.setActive(in.active() == null || in.active());
    }

    /** Adds a rate from a month on. Months already finalized keep the rate they were paid at. */
    @Transactional
    public UnionResponse addRate(Long unionId, RateRequest in, User actor) {
        StaffUnion u = union(unionId);
        if (in.calcMode() == CalcMode.PERCENT_OF_BASIC && in.rate().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("A percentage cannot exceed 100");
        }
        YearMonth from = YearMonth.parse(in.effectiveFrom());
        requireOpen(from, "A new rate");
        if (rates.existsByUnionAndEffectiveFrom(u, from.toString())) {
            throw new IllegalArgumentException(u.getCode() + " already has a rate from " + from + ". Remove it first to replace it.");
        }
        UnionDuesRate r = UnionDuesRate.builder().union(u).calcMode(in.calcMode()).rate(in.rate().setScale(4, RoundingMode.HALF_UP))
                .effectiveFrom(from.toString()).note(blankToNull(in.note())).build();
        r.setCreatedBy(actor.getUsername());
        r.setUpdatedBy(actor.getUsername());
        rates.save(r);
        return toResponse(u);
    }

    /** Removes a rate that no finalized month used yet, e.g. one entered by mistake. */
    @Transactional
    public UnionResponse removeRate(Long rateId, User actor) {
        UnionDuesRate r = rates.findById(rateId).orElseThrow(() -> new NoSuchElementException("Rate not found"));
        requireOpen(YearMonth.parse(r.getEffectiveFrom()), "A rate already used by a finalized payroll");
        StaffUnion u = r.getUnion();
        rates.delete(r);
        return toResponse(u);
    }

    private void requireOpen(YearMonth month, String what) {
        YearMonth lastFinal = lastFinalizedPeriod();
        if (lastFinal != null && !month.isAfter(lastFinal)) {
            throw new IllegalArgumentException(what + " cannot start in " + month + ": payroll is finalized up to " + lastFinal
                    + ". Start it in " + lastFinal.plusMonths(1) + " or later.");
        }
    }

    private YearMonth lastFinalizedPeriod() {
        return runs.findAllByOrderByPeriodDesc().stream().filter(r -> r.getStatus() == RunStatus.FINALIZED)
                .map(r -> YearMonth.parse(r.getPeriod())).findFirst().orElse(null);
    }

    // ---- officer: memberships ----

    @Transactional(readOnly = true)
    public List<MembershipResponse> listMembers() {
        return memberships.findAllWithUnionAndStaff().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        Map<Long, String> current = new HashMap<>();
        for (UnionMembership m : memberships.findAllWithUnionAndStaff()) {
            if (m.isCurrent()) current.put(m.getStaffProfile().getId(), m.getUnion().getCode());
        }
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(p -> new StaffOption(p.getId(), name(p), p.getStaffNumber(), p.getCategory(), current.get(p.getId())))
                .sorted(Comparator.comparing(StaffOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public MembershipResponse enrolStaff(EnrolRequest in, User actor) {
        StaffProfile p = staffProfiles.findById(in.staffProfileId()).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        StaffUnion u = union(in.unionId());
        UnionMembership m = enrol(p, u, in.joinDate(), blankToNull(in.note()), actor);
        if (p.getUser() != null && !Objects.equals(p.getUser().getId(), actor.getId())) {
            notifications.notify(p.getUser(), "You are now recorded as a member of " + u.getCode()
                    + " from " + m.getJoinDate() + ". Union dues will be deducted from your salary.", MY_LINK);
        }
        return toResponse(m);
    }

    @Transactional
    public MembershipResponse exitMember(Long membershipId, ExitRequest in, User actor) {
        UnionMembership m = memberships.findById(membershipId).orElseThrow(() -> new NoSuchElementException("Membership not found"));
        if (!m.isCurrent()) throw new IllegalArgumentException("This membership has already ended");
        end(m, in.exitDate(), blankToNull(in.reason()), actor);
        var user = m.getStaffProfile().getUser();
        if (user != null && !Objects.equals(user.getId(), actor.getId())) {
            notifications.notify(user, "Your membership of " + m.getUnion().getCode() + " ends on " + m.getExitDate()
                    + ". Union dues stop after that.", MY_LINK);
        }
        return toResponse(m);
    }

    UnionMembership enrol(StaffProfile p, StaffUnion u, LocalDate joinDate, String note, User actor) {
        if (!UnionDuesPayrollService.ON_PAYROLL.contains(p.getEmploymentStatus())) {
            throw new IllegalArgumentException("Only staff on the payroll can join a union, because dues are deducted from salary");
        }
        if (!u.isActive()) throw new IllegalArgumentException(u.getCode() + " is not taking new members");
        if (!u.covers(p.getCategory())) {
            throw new IllegalArgumentException(u.getCode() + " is for " + categories(u) + " staff; "
                    + name(p) + " is " + label(p.getCategory()) + " staff");
        }
        List<UnionMembership> past = memberships.findByStaffProfileOrderByJoinDateDescIdDesc(p);
        UnionMembership open = past.stream().filter(UnionMembership::isCurrent).findFirst().orElse(null);
        if (open != null) {
            throw new IllegalArgumentException(name(p) + " is already a member of " + open.getUnion().getCode()
                    + ". End that membership first.");
        }
        past.stream().map(UnionMembership::getExitDate).filter(Objects::nonNull).max(Comparator.naturalOrder())
                .filter(exit -> !joinDate.isAfter(exit))
                .ifPresent(exit -> {
                    throw new IllegalArgumentException("The join date must be after the last membership ended (" + exit + ")");
                });
        UnionMembership m = UnionMembership.builder().union(u).staffProfile(p).joinDate(joinDate).note(note).build();
        m.setCreatedBy(actor.getUsername());
        m.setUpdatedBy(actor.getUsername());
        return memberships.save(m);
    }

    private void end(UnionMembership m, LocalDate exitDate, String reason, User actor) {
        if (exitDate.isBefore(m.getJoinDate())) throw new IllegalArgumentException("The exit date cannot be before the join date (" + m.getJoinDate() + ")");
        m.setExitDate(exitDate);
        m.setExitReason(reason);
        m.setUpdatedBy(actor.getUsername());
        m.setUpdatedAt(Instant.now(clock));
        memberships.save(m);
    }

    // ---- officer: remittance ----

    /**
     * What each union is owed for a month: the dues the finalized run deducted, or, while the month's run is still a
     * draft, what it would deduct.
     */
    @Transactional(readOnly = true)
    public Remittance remittance(String period, Long unionId) {
        YearMonth month = parseMonth(period);
        PayrollRun run = runs.findByPeriod(month.toString()).orElse(null);
        List<Item> items = new ArrayList<>();
        String status;
        if (run == null) {
            status = "NONE";
        } else if (run.getStatus() == RunStatus.FINALIZED) {
            status = "FINALIZED";
            for (UnionDuesDeduction d : deductions.findByPeriodOrderByIdAsc(month.toString())) {
                items.add(new Item(d.getUnion(), d.getStaffProfile(), d.getBasic(), d.getRateDescription(), d.getAmount()));
            }
        } else {
            status = "DRAFT";
            for (Payslip slip : payslips.findByRunOrderByStaffProfileStaffNumberAsc(run)) {
                for (PayslipLine line : slip.getLines()) {
                    String ref = line.getReference();
                    if (ref == null || !ref.startsWith(UnionDuesPayrollService.DUES_REF)) continue;
                    memberships.findById(Long.valueOf(ref.substring(UnionDuesPayrollService.DUES_REF.length()))).ifPresent(m ->
                            items.add(new Item(m.getUnion(), slip.getStaffProfile(), slip.getBasic(),
                                    payroll.rateFor(m.getUnion(), month).map(UnionDuesPayrollService::describe).orElse(null),
                                    line.getAmount())));
                }
            }
        }
        Map<Long, List<Item>> byUnion = new TreeMap<>();
        Map<Long, StaffUnion> who = new HashMap<>();
        for (Item i : items) {
            if (unionId != null && !i.union().getId().equals(unionId)) continue;
            who.put(i.union().getId(), i.union());
            byUnion.computeIfAbsent(i.union().getId(), k -> new ArrayList<>()).add(i);
        }
        List<RemittanceUnion> out = new ArrayList<>();
        BigDecimal grand = BigDecimal.ZERO;
        int count = 0;
        for (var en : byUnion.entrySet()) {
            StaffUnion u = who.get(en.getKey());
            List<RemittanceRow> rows = en.getValue().stream()
                    .map(i -> new RemittanceRow(i.staff().getStaffNumber(), name(i.staff()), i.basic(), i.rate(), money(i.amount())))
                    .sorted(Comparator.comparing(RemittanceRow::staffNumber)).toList();
            BigDecimal total = rows.stream().map(RemittanceRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new RemittanceUnion(u.getId(), u.getCode(), u.getName(), u.getRemittanceDetails(), rows.size(), money(total), rows));
            grand = grand.add(total);
            count += rows.size();
        }
        out.sort(Comparator.comparing(RemittanceUnion::code));
        return new Remittance(month.toString(), status, out, count, money(grand));
    }

    private record Item(StaffUnion union, StaffProfile staff, BigDecimal basic, String rate, BigDecimal amount) {}

    @Transactional(readOnly = true)
    public byte[] remittanceCsv(String period, Long unionId) {
        Remittance r = remittance(period, unionId);
        StringBuilder sb = new StringBuilder("Month,Union,Staff number,Name,Monthly basic,Rate,Dues\n");
        for (RemittanceUnion u : r.unions()) {
            for (RemittanceRow row : u.rows()) {
                sb.append(String.join(",", r.period(), csv(u.code()), csv(row.staffNumber()), csv(row.staffName()),
                        row.basic() == null ? "" : plain(row.basic()), csv(row.rateDescription()), plain(row.amount()))).append('\n');
            }
            sb.append(String.join(",", r.period(), csv(u.code() + " total"), "", csv(u.members() + " members"), "", "",
                    plain(u.total()))).append('\n');
        }
        sb.append(String.join(",", r.period(), "Total", "", csv(r.members() + " members"), "", "", plain(r.total()))).append('\n');
        if (!"FINALIZED".equals(r.status())) {
            sb.append(r.period()).append(",\"Not final: payroll for this month is not finalized\",,,,,\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---- mapping ----

    UnionResponse toResponse(StaffUnion u) {
        YearMonth now = YearMonth.now(clock);
        YearMonth lastFinal = u.getId() == null ? null : lastFinalizedPeriod();
        List<UnionDuesRate> all = u.getId() == null ? List.of() : rates.findByUnionOrderByEffectiveFromDesc(u);
        List<RateResponse> list = all.stream().map(r -> toResponse(r, lastFinal)).toList();
        RateResponse current = payroll.rateFor(u, now).map(r -> toResponse(r, lastFinal)).orElse(null);
        long members = u.getId() == null ? 0 : memberships.countByUnionAndExitDateIsNull(u);
        return new UnionResponse(u.getId(), u.getCode(), u.getName(), u.getCoveredCategories(), u.getRemittanceDetails(),
                u.isActive(), members, current, list);
    }

    private RateResponse toResponse(UnionDuesRate r, YearMonth lastFinal) {
        boolean removable = lastFinal == null || YearMonth.parse(r.getEffectiveFrom()).isAfter(lastFinal);
        return new RateResponse(r.getId(), r.getCalcMode(), r.getRate(), r.getEffectiveFrom(), r.getNote(),
                UnionDuesPayrollService.describe(r), r.getCreatedBy(), r.getCreatedAt(), removable);
    }

    MembershipResponse toResponse(UnionMembership m) {
        StaffProfile p = m.getStaffProfile();
        StaffUnion u = m.getUnion();
        YearMonth now = YearMonth.now(clock);
        BigDecimal dues = null;
        String rate = null;
        String warning = null;
        if (m.isCurrent()) {
            UnionDuesRate r = payroll.rateFor(u, now).orElse(null);
            if (r != null) {
                rate = UnionDuesPayrollService.describe(r);
                BigDecimal basic = monthlyBasic(p);
                if (r.getCalcMode() == CalcMode.FIXED || basic != null) dues = UnionDuesPayrollService.dues(r, basic);
            }
            warning = payroll.manualDeduction(p, u, now)
                    .map(d -> "A " + d + " already takes union dues, so " + u.getCode()
                            + " dues are not deducted automatically. Stop it in Loans & deductions (or Payroll) to switch to automatic check-off.")
                    .orElse(null);
        }
        return new MembershipResponse(m.getId(), u.getId(), u.getCode(), u.getName(), p.getId(), name(p), p.getStaffNumber(),
                p.getCategory(), m.getJoinDate(), m.getExitDate(), m.getExitReason(), m.getNote(), m.isCurrent(), dues, rate, warning);
    }

    private DeductionResponse toResponse(UnionDuesDeduction d) {
        return new DeductionResponse(d.getId(), d.getPeriod(), d.getUnion().getCode(), d.getAmount(), d.getBasic(), d.getRateDescription());
    }

    /** Monthly basic from the salary scale, as payroll works it out; null without a grade or scale. */
    private BigDecimal monthlyBasic(StaffProfile p) {
        if (p.getGradeLevel() == null || p.getGradeStep() == null) return null;
        return scales.findByGradeLevelAndGradeStep(p.getGradeLevel(), p.getGradeStep())
                .map(s -> s.getAnnualBasic().divide(TWELVE, 2, RoundingMode.HALF_UP)).orElse(null);
    }

    // ---- helpers ----

    private StaffUnion union(Long id) {
        return unions.findById(id).orElseThrow(() -> new NoSuchElementException("Union not found"));
    }

    private StaffProfile profileOf(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new IllegalArgumentException("You have no staff profile"));
    }

    private static YearMonth parseMonth(String period) {
        try {
            return YearMonth.parse(period);
        } catch (DateTimeException | NullPointerException e) {
            throw new IllegalArgumentException("The month must look like 2027-03");
        }
    }

    private static String categories(StaffUnion u) {
        return String.join(" and ", u.getCoveredCategories().stream().sorted().map(UnionService::label).toList());
    }

    private static String label(StaffCategory c) {
        return c == null ? "uncategorised" : c == StaffCategory.ACADEMIC ? "academic" : "non-academic";
    }

    static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static String plain(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
