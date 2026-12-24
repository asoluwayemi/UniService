package com.uniservice.retirement.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.benefits.dto.BenefitsDtos.PensionAccountRequest;
import com.uniservice.benefits.dto.BenefitsDtos.PensionAccountResponse;
import com.uniservice.benefits.entity.PensionAccount;
import com.uniservice.benefits.entity.PensionBasis;
import com.uniservice.benefits.entity.PensionSettings;
import com.uniservice.benefits.repository.PensionAccountRepository;
import com.uniservice.benefits.service.BenefitsService;
import com.uniservice.benefits.service.PensionSettingsProvider;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.documents.dto.StaffDocumentResponse;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.documents.service.StaffDocumentService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.payroll.entity.Payslip;
import com.uniservice.payroll.entity.RunStatus;
import com.uniservice.payroll.repository.PayslipRepository;
import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.dto.RetirementDtos.*;
import com.uniservice.retirement.entity.ChecklistItem;
import com.uniservice.retirement.entity.RetirementChecklistEntry;
import com.uniservice.retirement.entity.RetirementNotice;
import com.uniservice.retirement.repository.RetirementChecklistEntryRepository;
import com.uniservice.retirement.repository.RetirementNoticeRepository;
import com.uniservice.separation.dto.SeparationDtos.SeparationResponse;
import com.uniservice.separation.dto.SeparationDtos.SubmitSeparationRequest;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.separation.service.SeparationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Pension and retirement planning: each staff member's retirement date and countdown, their Contributory Pension
 * Scheme position from payroll with a projection, their pre-retirement checklist, HR's list of retirements ahead, the
 * 12 / 6 / 3 month notices and opening the retirement exit case. Every figure about the future is an estimate.
 */
@Service
@RequiredArgsConstructor
public class RetirementService {

    static final String RETIREMENTS_LINK = "/retirements";
    static final String MY_LINK = "/my-retirement";
    private static final List<SeparationStatus> OPEN_EXIT = List.of(SeparationStatus.SUBMITTED, SeparationStatus.APPROVED);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_RETURN = BigDecimal.valueOf(30);
    private static final Set<Integer> HORIZONS = Set.of(3, 6, 12, 24);

    private final RetirementRule rule;
    private final RetirementProperties props;
    private final StaffProfileRepository staffProfiles;
    private final PayslipRepository payslips;
    private final PensionAccountRepository pensionAccounts;
    private final PensionSettingsProvider pensionSettings;
    private final BenefitsService benefits;
    private final RetirementChecklistEntryRepository checklist;
    private final RetirementNoticeRepository notices;
    private final StaffDocumentService documents;
    private final StaffDocumentRepository staffDocuments;
    private final SeparationRequestRepository separations;
    private final SeparationService separationService;
    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public RetirementSummary mine(User user, BigDecimal annualReturn, BigDecimal statementBalance) {
        return summary(myProfile(user), annualReturn, statementBalance);
    }

    @Transactional
    public RetirementSummary tick(User user, ChecklistItem item, boolean done) {
        StaffProfile p = myProfile(user);
        RetirementChecklistEntry e = entry(p, item, user);
        e.setDone(done);
        e.setDoneAt(done ? clock.instant() : null);
        if (!done) e.setDocument(null);
        save(e, user);
        return summary(p, null, null);
    }

    /** Uploads a copy into the staff member's documents and ticks the item off. */
    @Transactional
    public RetirementSummary upload(User user, ChecklistItem item, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose a file to upload");
        StaffProfile p = myProfile(user);
        StaffDocumentResponse doc = documents.upload(p.getId(), file, item.documentType(), "Retirement: " + item.label(), null, user);
        RetirementChecklistEntry e = entry(p, item, user);
        e.setDone(true);
        e.setDoneAt(clock.instant());
        e.setDocument(staffDocuments.getReferenceById(doc.id()));
        save(e, user);
        return summary(p, null, null);
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public RetirementSummary forStaff(Long staffProfileId) {
        return summary(find(staffProfileId), null, null);
    }

    /** HR records the PFA and RSA PIN (or an exemption) for a staff member; stored with Pension & Benefits. */
    @Transactional
    public PensionAccountResponse savePension(Long staffProfileId, PensionAccountRequest request, User actor) {
        return benefits.saveAccount(staffProfileId, request, actor);
    }

    /**
     * Staff retiring within the next {@code months} (3, 6, 12 or 24), optionally in one unit (with its sub-units) and
     * one category. Staff already past their retirement date who are still serving are always included, first.
     */
    @Transactional(readOnly = true)
    public RetirementsAhead ahead(int months, Long orgUnitId, StaffCategory category) {
        if (!HORIZONS.contains(months)) throw new IllegalArgumentException("Choose 3, 6, 12 or 24 months");
        LocalDate today = today();
        LocalDate cutoff = today.plusMonths(months);
        List<StaffProfile> staff = inService().stream()
                .filter(p -> category == null || p.getCategory() == category)
                .filter(p -> orgUnitId == null || inUnit(p.getOrgUnit(), orgUnitId))
                .toList();
        int missing = 0;
        List<Map.Entry<StaffProfile, RetirementRule.Result>> due = new ArrayList<>();
        for (StaffProfile p : staff) {
            RetirementRule.Result r = rule.retirement(p);
            if (r == null) {
                if (RetirementRule.isPensionable(p)) missing++;
                continue;
            }
            if (!r.date().isAfter(cutoff)) due.add(Map.entry(p, r));
        }
        Map<Long, Long> done = checklist.findByStaffProfileInAndDoneTrue(due.stream().map(Map.Entry::getKey).toList()).stream()
                .collect(Collectors.groupingBy(e -> e.getStaffProfile().getId(), Collectors.counting()));
        List<RetirementRow> rows = due.stream()
                .map(e -> row(e.getKey(), e.getValue(), today, done.getOrDefault(e.getKey().getId(), 0L).intValue()))
                .sorted(Comparator.comparing(RetirementRow::retirementDate).thenComparing(RetirementRow::staffName))
                .toList();
        int pastDue = (int) rows.stream().filter(RetirementRow::pastDue).count();
        return new RetirementsAhead(months, rows, pastDue, missing);
    }

    @Transactional(readOnly = true)
    public byte[] aheadCsv(int months, Long orgUnitId, StaffCategory category) {
        StringBuilder csv = new StringBuilder("Staff number,Name,Designation,Unit,Category,Date of birth,Service start,"
                + "Retirement date,Rule,Days left,Past due,Exit case,Checklist done\n");
        for (RetirementRow r : ahead(months, orgUnitId, category).rows()) {
            csv.append(String.join(",", cell(r.staffNumber()), cell(r.staffName()), cell(r.designation()),
                    cell(r.orgUnitName()), cell(r.category() == null ? null : r.category().name()),
                    cell(r.dateOfBirth()), cell(r.serviceStart()), cell(r.retirementDate()), cell(r.basisLabel()),
                    String.valueOf(r.daysLeft()), r.pastDue() ? "Yes" : "No", cell(r.exitStatus()),
                    r.checklistDone() + "/" + r.checklistTotal())).append('\n');
        }
        return csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Opens the retirement exit case in Offboarding (approved at once, clearance starts) when retirement is near or past. */
    @Transactional
    public SeparationResponse startCase(Long staffProfileId, StartCaseRequest request, User actor) {
        StaffProfile p = find(staffProfileId);
        RetirementRule.Result r = rule.retirement(p);
        if (r == null) throw new IllegalArgumentException("This staff member has no statutory retirement date to act on.");
        LocalDate today = today();
        if (r.date().isAfter(today.plusMonths(props.getCaseWindowMonths()))) {
            throw new IllegalArgumentException("Retirement on " + r.date() + " is more than " + props.getCaseWindowMonths()
                    + " months away; open the case nearer the time.");
        }
        LocalDate lastDay = request != null && request.lastWorkingDay() != null ? request.lastWorkingDay()
                : (r.date().isBefore(today) ? today : r.date());
        String reason = request != null && request.reason() != null && !request.reason().isBlank() ? request.reason().trim()
                : "Statutory retirement on " + r.date() + " (" + r.label().toLowerCase(Locale.ROOT) + ")";
        return separationService.initiate(p.getId(), new SubmitSeparationRequest(SeparationType.RETIREMENT, reason, lastDay), actor);
    }

    // ---- notices ----

    /**
     * Tells each staff member, and the head of their unit, when retirement is 12, 6 and 3 months away. Each milestone is
     * sent once per retirement date; when several are due together (someone added late) only the nearest is sent and
     * the earlier ones are recorded as passed. HR gets one summary. Returns how many staff were told.
     */
    @Transactional
    public int sendMilestoneNotices() {
        LocalDate today = today();
        List<Integer> milestones = props.getNoticeMonths().stream().filter(m -> m != null && m > 0)
                .distinct().sorted(Comparator.reverseOrder()).toList();
        int told = 0;
        for (StaffProfile p : inService()) {
            RetirementRule.Result r = rule.retirement(p);
            if (r == null || !r.date().isAfter(today)) continue;
            List<Integer> reached = milestones.stream().filter(m -> !today.isBefore(r.date().minusMonths(m))).toList();
            if (reached.isEmpty()) continue;
            List<Integer> fresh = reached.stream()
                    .filter(m -> !notices.existsByStaffProfileAndRetirementDateAndMonthsBefore(p, r.date(), m)).toList();
            if (fresh.isEmpty()) continue;
            int nearest = reached.get(reached.size() - 1);
            for (int m : fresh) {
                RetirementNotice n = RetirementNotice.builder().staffProfile(p).retirementDate(r.date()).monthsBefore(m)
                        .sent(m == nearest).build();
                n.setCreatedBy("system");
                n.setUpdatedBy("system");
                notices.save(n);
            }
            if (!fresh.contains(nearest)) continue; // the nearest was already sent; only older ones were missing
            Period left = Period.between(today, r.date());
            String when = describe(left);
            if (p.getUser() != null) {
                notifications.notify(p.getUser(), "You are due to retire on " + r.date() + ", in " + when + " ("
                        + r.label().toLowerCase(Locale.ROOT) + "). Open My retirement to see your pension estimate and "
                        + "start gathering your documents. If the date looks wrong, check your date of birth and first "
                        + "appointment date with HR.", MY_LINK);
            }
            User head = headOf(p);
            if (head != null) {
                notifications.notify(head, name(p) + " (" + p.getStaffNumber() + ") is due to retire on " + r.date()
                        + ", in " + when + ". Please plan the handover of their duties.", null);
            }
            told++;
        }
        if (told > 0) {
            String message = told + " staff member" + (told == 1 ? " has" : "s have") + " been told about a coming retirement.";
            users.findByRoles_NameAndEnabledTrue("HR_ADMIN").forEach(hr -> notifications.notify(hr, message, RETIREMENTS_LINK));
        }
        return told;
    }

    // ---- dashboard ----

    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        staffProfiles.findByUser(user).filter(p -> p.getEmploymentStatus() != EmploymentStatus.SEPARATED).ifPresent(p -> {
            RetirementRule.Result r = rule.retirement(p);
            if (r == null || r.date().isAfter(today.plusMonths(12))) return;
            long done = checklist.findByStaffProfile(p).stream().filter(RetirementChecklistEntry::isDone).count();
            int total = ChecklistItem.values().length;
            if (done < total) {
                out.add(PendingAction.item("Retirement", "Get your retirement documents ready",
                        done + " of " + total + " gathered. You retire on " + r.date() + ".", MY_LINK, r.date(), today));
            }
        });
        if (authorities.contains("RETIREMENT_MANAGE")) {
            long past = inService().stream().map(rule::retirement)
                    .filter(r -> r != null && r.date().isBefore(today)).count();
            if (past > 0) out.add(PendingAction.queue("Retirement", "Staff past their retirement date still serving", RETIREMENTS_LINK, past));
        }
        return out;
    }

    // ---- summary ----

    RetirementSummary summary(StaffProfile p, BigDecimal annualReturn, BigDecimal statementBalance) {
        LocalDate today = today();
        RetirementRule.Result r = rule.retirement(p);
        RetirementInfo info = info(p, r, today);
        ContributionSummary contributions = contributions(p);
        Projection projection = projection(r, today, contributions, annualReturn, statementBalance);
        Map<ChecklistItem, RetirementChecklistEntry> entries = checklist.findByStaffProfile(p).stream()
                .collect(Collectors.toMap(RetirementChecklistEntry::getItem, e -> e, (a, b) -> a));
        List<ChecklistEntryView> items = Arrays.stream(ChecklistItem.values()).map(item -> {
            RetirementChecklistEntry e = entries.get(item);
            boolean done = e != null && e.isDone();
            return new ChecklistEntryView(item.name(), item.label(), item.hint(), done, done ? e.getDoneAt() : null,
                    e == null || e.getDocument() == null ? null : e.getDocument().getId(),
                    e == null || e.getDocument() == null ? null : e.getDocument().getStoredDocument().getOriginalFilename());
        }).toList();
        int doneCount = (int) items.stream().filter(ChecklistEntryView::done).count();
        SeparationRequest exit = latestExit(p);
        return new RetirementSummary(p.getId(), name(p), p.getStaffNumber(), info, pension(p), contributions, projection,
                items, doneCount, exit == null ? null : exit.getStatus().name(), exit == null ? null : exit.getId());
    }

    RetirementInfo info(StaffProfile p, RetirementRule.Result r, LocalDate today) {
        if (r == null) {
            String missing = !RetirementRule.isPensionable(p)
                    ? "Contract and adjunct appointments have no statutory retirement date."
                    : "Your date of birth and date of first appointment are not recorded. Ask HR to add them.";
            return new RetirementInfo(null, null, null, null, rule.isProfessorial(p), p.getDateOfBirth(),
                    RetirementRule.serviceStart(p), null, null, 0, 0, 0, 0, false, missing);
        }
        boolean past = r.date().isBefore(today);
        Period left = past ? Period.ZERO : Period.between(today, r.date());
        String missing = p.getDateOfBirth() == null ? "Date of birth is not recorded, so only the years of service are counted."
                : RetirementRule.serviceStart(p) == null ? "Date of first appointment is not recorded, so only age is counted." : null;
        return new RetirementInfo(r.date(), r.basis().name(), r.label(), r.rule(), r.professorial(), p.getDateOfBirth(),
                r.serviceStart(), r.byAge(), r.byService(), left.getYears(), left.getMonths(),
                (int) left.toTotalMonths(), ChronoUnit.DAYS.between(today, r.date()), past, missing);
    }

    ContributionSummary contributions(StaffProfile p) {
        PensionSettings s = pensionSettings.get();
        List<Payslip> slips = payslips.findByStaffProfileAndRunStatusOrderByRunPeriodDesc(p, RunStatus.FINALIZED);
        BigDecimal employee = BigDecimal.ZERO, employer = BigDecimal.ZERO;
        int months = 0;
        String first = null, last = null;
        BigDecimal lastMonthly = BigDecimal.ZERO;
        TreeMap<Integer, BigDecimal[]> years = new TreeMap<>(Comparator.reverseOrder());
        for (Payslip slip : slips) {
            BigDecimal ee = nz(slip.getPensionEmployee()), er = nz(slip.getPensionEmployer());
            if (ee.signum() == 0 && er.signum() == 0) continue;
            String period = slip.getRun().getPeriod();
            if (last == null) { last = period; lastMonthly = ee.add(er); }
            first = period;
            months++;
            employee = employee.add(ee);
            employer = employer.add(er);
            BigDecimal[] y = years.computeIfAbsent(Integer.parseInt(period.substring(0, 4)), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            y[0] = y[0].add(ee);
            y[1] = y[1].add(er);
        }
        List<YearTotal> byYear = years.entrySet().stream()
                .map(e -> new YearTotal(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[0].add(e.getValue()[1]))).toList();
        return new ContributionSummary(s.getEmployeeRate(), s.getEmployerRate(),
                s.getBasis() == PensionBasis.BASIC ? "Basic salary" : "Monthly emoluments (basic plus allowances)",
                employee, employer, employee.add(employer), months, first, last, lastMonthly, byYear);
    }

    /**
     * Future value of the starting balance plus a fixed monthly contribution, compounded monthly at the assumed yearly
     * return. Null when there is no future retirement date.
     */
    Projection projection(RetirementRule.Result r, LocalDate today, ContributionSummary c, BigDecimal annualReturn, BigDecimal statementBalance) {
        if (r == null || !r.date().isAfter(today)) return null;
        BigDecimal rate = annualReturn == null ? props.getDefaultAnnualReturn() : annualReturn;
        if (rate.signum() < 0 || rate.compareTo(MAX_RETURN) > 0) {
            throw new IllegalArgumentException("The assumed return must be between 0% and 30% a year");
        }
        if (statementBalance != null && statementBalance.signum() < 0) {
            throw new IllegalArgumentException("The RSA balance cannot be negative");
        }
        boolean fromStatement = statementBalance != null;
        BigDecimal start = fromStatement ? statementBalance : c.totalToDate();
        int n = (int) Period.between(today, r.date()).toTotalMonths();
        BigDecimal monthly = c.lastMonthlyContribution();
        double i = Math.pow(1 + rate.doubleValue() / 100.0, 1.0 / 12) - 1;
        double growth = Math.pow(1 + i, n);
        double fv = start.doubleValue() * growth + monthly.doubleValue() * (i == 0 ? n : (growth - 1) / i);
        String note = "Estimate only, not financial advice. Assumes " + rate.stripTrailingZeros().toPlainString()
                + "% a year and the latest monthly contribution (" + monthly.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + ") every month until retirement; salary changes, fees and actual fund returns will differ."
                + (fromStatement ? "" : " Starts from contributions to date, which leaves out returns already earned: enter "
                + "the balance on your latest RSA statement for a better estimate.")
                + (monthly.signum() == 0 ? " No pension deduction has been recorded through payroll yet." : "");
        return new Projection(rate, money(start), fromStatement, n, money(monthly),
                money(monthly.multiply(BigDecimal.valueOf(n))), BigDecimal.valueOf(fv).setScale(2, RoundingMode.HALF_UP), note);
    }

    // ---- helpers ----

    private RetirementRow row(StaffProfile p, RetirementRule.Result r, LocalDate today, int checklistDone) {
        boolean past = r.date().isBefore(today);
        SeparationRequest exit = latestExit(p);
        boolean open = exit != null && OPEN_EXIT.contains(exit.getStatus());
        boolean canStart = !open && !r.date().isAfter(today.plusMonths(props.getCaseWindowMonths()));
        return new RetirementRow(p.getId(), name(p), p.getStaffNumber(), p.getDesignation(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getId(), p.getOrgUnit() == null ? null : p.getOrgUnit().getName(),
                p.getCategory(), p.getDateOfBirth(), r.serviceStart(), r.date(), r.label(), r.professorial(),
                ChronoUnit.DAYS.between(today, r.date()), past ? 0 : (int) Period.between(today, r.date()).toTotalMonths(),
                past, exit == null ? null : exit.getStatus().name(), exit == null ? null : exit.getId(),
                checklistDone, ChecklistItem.values().length, canStart);
    }

    /** The open exit case if there is one, otherwise the most recent one; null when none. */
    private SeparationRequest latestExit(StaffProfile p) {
        List<SeparationRequest> all = separations.findByStaffProfileOrderByCreatedAtDesc(p);
        if (all == null || all.isEmpty()) return null;
        return all.stream().filter(s -> OPEN_EXIT.contains(s.getStatus())).findFirst()
                .orElse(all.stream().filter(s -> s.getStatus() == SeparationStatus.COMPLETED).findFirst().orElse(null));
    }

    private PensionAccountView pension(StaffProfile p) {
        PensionAccount a = pensionAccounts.findByStaffProfile(p).orElse(null);
        return a == null ? new PensionAccountView(false, null, null, false, null)
                : new PensionAccountView(true, a.getPfaName(), a.getRsaPin(), a.isExempt(), a.getExemptionReason());
    }

    private RetirementChecklistEntry entry(StaffProfile p, ChecklistItem item, User actor) {
        return checklist.findByStaffProfileAndItem(p, item).orElseGet(() -> {
            RetirementChecklistEntry e = RetirementChecklistEntry.builder().staffProfile(p).item(item).build();
            e.setCreatedBy(actor.getUsername());
            return e;
        });
    }

    private void save(RetirementChecklistEntry e, User actor) {
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(Instant.now());
        checklist.save(e);
    }

    /** The head of the staff member's unit, or of the nearest parent unit with a head who is someone else. */
    static User headOf(StaffProfile p) {
        Long self = p.getUser() == null ? null : p.getUser().getId();
        OrgUnit unit = p.getOrgUnit();
        for (int depth = 0; unit != null && depth < 10; depth++, unit = unit.getParent()) {
            User head = unit.getHead();
            if (head != null && (self == null || !self.equals(head.getId()))) return head;
        }
        return null;
    }

    private static boolean inUnit(OrgUnit unit, Long orgUnitId) {
        for (int depth = 0; unit != null && depth < 10; depth++, unit = unit.getParent()) {
            if (orgUnitId.equals(unit.getId())) return true;
        }
        return false;
    }

    static String describe(Period left) {
        long months = left.toTotalMonths();
        if (months >= 1) {
            if (left.getDays() >= 15) months++;
            return months + " month" + (months == 1 ? "" : "s");
        }
        return left.getDays() + " day" + (left.getDays() == 1 ? "" : "s");
    }

    private static String cell(Object value) {
        if (value == null) return "";
        String s = value.toString();
        // Guard against spreadsheet formula injection, then quote when needed.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private List<StaffProfile> inService() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You do not have a staff record yet"));
    }

    private StaffProfile find(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff profile not found"));
    }

    private static String name(StaffProfile p) {
        User u = p.getUser();
        String n = u == null ? "" : ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return n.isEmpty() ? p.getStaffNumber() : n;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
