package com.uniservice.declarations.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.declarations.dto.DeclarationDtos.*;
import com.uniservice.declarations.entity.*;
import com.uniservice.declarations.repository.DeclarationPeriodRepository;
import com.uniservice.declarations.repository.DeclarationRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Asset and interest declarations. Staff fill in and submit their own declaration for each period they are part of;
 * a submitted version is read-only and amending it makes the next version. Declarations are confidential: apart from
 * the staff member, only holders of {@link #PERMISSION} may open one, and each time they do it is written to the
 * audit log. The compliance list shows who has submitted, never what they declared.
 */
@Service
@RequiredArgsConstructor
public class DeclarationService {

    public static final String PERMISSION = "DECLARATION_REVIEW";
    static final String LINK = "/my-declarations";
    static final String MANAGE_LINK = "/declarations/manage";
    /** Six or more digits in a row look like an account number, which must never be stored. */
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("\\d[\\d\\s-]{4,}\\d");

    private final DeclarationPeriodRepository periods;
    private final DeclarationRepository declarations;
    private final StaffProfileRepository staffProfiles;
    private final NotificationService notifications;
    private final AuditService audit;
    private final ObjectMapper json;
    private final Clock clock;

    /** Days before the deadline on which staff who have not submitted are reminded. */
    @Value("${app.declarations.reminder-days:14,3}")
    private List<Integer> reminderDays = List.of(14, 3);

    // ---- staff ----

    /** Periods open to the person, and earlier periods they declared in; those still to do first. */
    @Transactional(readOnly = true)
    public List<MyPeriod> mine(User user) {
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        if (profile.isEmpty()) return List.of();
        StaffProfile p = profile.get();
        LocalDate today = today();
        List<Declaration> my = declarations.findByStaffProfile(p);
        Map<Long, List<Declaration>> byPeriod = my.stream().collect(Collectors.groupingBy(d -> d.getPeriod().getId()));
        Map<Long, DeclarationPeriod> shown = new LinkedHashMap<>();
        periods.findByStatusOrderByDeadlineAsc(PeriodStatus.OPEN).stream()
                .filter(x -> x.isLiveOn(today) && inAudience(x, p))
                .forEach(x -> shown.put(x.getId(), x));
        my.stream().map(Declaration::getPeriod)
                .filter(x -> x.getStatus() != PeriodStatus.DRAFT)
                .forEach(x -> shown.putIfAbsent(x.getId(), x));
        return shown.values().stream()
                .map(x -> myPeriod(x, byPeriod.getOrDefault(x.getId(), List.of()), today))
                .sorted(Comparator.comparing((MyPeriod m) -> !needsAction(m))
                        .thenComparing(MyPeriod::deadline, Comparator.reverseOrder()))
                .toList();
    }

    @Transactional(readOnly = true)
    public MyDeclaration myDeclaration(Long periodId, User user) {
        StaffProfile p = myProfile(user);
        DeclarationPeriod period = find(periodId);
        List<Declaration> versions = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p);
        if (versions.isEmpty() && !(period.isLiveOn(today()) && inAudience(period, p))) {
            throw new NoSuchElementException("Declaration period not found");
        }
        return toMine(period, versions);
    }

    @Transactional
    public MyDeclaration saveDraft(Long periodId, SaveDraft req, User user) {
        StaffProfile p = myProfile(user);
        DeclarationPeriod period = livePeriodFor(periodId, p);
        Declaration draft = editableDraft(period, p);
        draft.setContent(write(clean(req.content())));
        draft.setUpdatedBy(user.getUsername());
        declarations.save(draft);
        return toMine(period, declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p));
    }

    @Transactional
    public MyDeclaration submit(Long periodId, SubmitDeclaration req, User user) {
        if (!req.confirmed()) {
            throw new IllegalArgumentException("Please confirm that your declaration is true and complete");
        }
        StaffProfile p = myProfile(user);
        DeclarationPeriod period = livePeriodFor(periodId, p);
        Declaration draft = editableDraft(period, p);
        List<Declaration> versions = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p);
        Instant now = clock.instant();
        for (Declaration earlier : versions) {
            if (earlier.getStatus() == DeclarationStatus.SUBMITTED) earlier.setStatus(DeclarationStatus.SUPERSEDED);
        }
        draft.setContent(write(clean(req.content())));
        draft.setConfirmed(true);
        draft.setStatus(DeclarationStatus.SUBMITTED);
        draft.setSubmittedAt(now);
        draft.setLate(period.isPastDeadlineOn(today()));
        draft.setReviewStatus(ReviewStatus.PENDING);
        draft.setUpdatedBy(user.getUsername());
        declarations.save(draft);
        return toMine(period, declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p));
    }

    /** Starts a new version from the latest submitted one. The submitted version stays as it is. */
    @Transactional
    public MyDeclaration amend(Long periodId, User user) {
        StaffProfile p = myProfile(user);
        DeclarationPeriod period = livePeriodFor(periodId, p);
        List<Declaration> versions = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p);
        if (versions.isEmpty() || versions.get(0).getStatus() == DeclarationStatus.DRAFT) {
            throw new IllegalArgumentException("There is no submitted declaration to amend");
        }
        Declaration latest = versions.get(0);
        declarations.save(Declaration.builder().period(period).staffProfile(p).version(latest.getVersion() + 1)
                .status(DeclarationStatus.DRAFT).content(latest.getContent()).build());
        return toMine(period, declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p));
    }

    /** Throws away the unsubmitted draft or amendment. A submitted version is never deleted. */
    @Transactional
    public MyDeclaration discardDraft(Long periodId, User user) {
        StaffProfile p = myProfile(user);
        DeclarationPeriod period = find(periodId);
        List<Declaration> versions = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p);
        if (versions.isEmpty() || versions.get(0).getStatus() != DeclarationStatus.DRAFT) {
            throw new IllegalArgumentException("There is no draft to discard");
        }
        declarations.delete(versions.get(0));
        List<Declaration> rest = versions.subList(1, versions.size());
        if (rest.isEmpty() && !(period.isLiveOn(today()) && inAudience(period, p))) {
            throw new NoSuchElementException("Declaration period not found");
        }
        return toMine(period, rest);
    }

    /** Items for the dashboard's "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        for (MyPeriod m : mine(user)) {
            if (!m.open()) continue;
            if (m.status() == MyStatus.NOT_STARTED || m.status() == MyStatus.DRAFT) {
                out.add(PendingAction.item("Declarations", "Submit your asset declaration: " + m.title(),
                        m.status() == MyStatus.DRAFT ? "Your draft is saved but not yet submitted" : "Declare your assets and interests by " + m.deadline(),
                        LINK, m.deadline(), today));
            } else if (m.status() == MyStatus.AMENDING) {
                out.add(PendingAction.item("Declarations", "Finish your amended declaration: " + m.title(),
                        "Submit the amendment, or discard it to keep your earlier declaration", LINK, null, today));
            }
        }
        if (authorities.contains(PERMISSION)) {
            long toReview = declarations.countByStatusAndReviewStatus(DeclarationStatus.SUBMITTED, ReviewStatus.PENDING);
            if (toReview > 0) out.add(PendingAction.queue("Declarations", "Asset declarations to review", MANAGE_LINK, toReview));
            long followUp = declarations.countByStatusAndReviewStatus(DeclarationStatus.SUBMITTED, ReviewStatus.FOLLOW_UP);
            if (followUp > 0) out.add(PendingAction.queue("Declarations", "Asset declarations flagged for follow-up", MANAGE_LINK, followUp));
        }
        return out;
    }

    // ---- compliance: periods ----

    @Transactional(readOnly = true)
    public List<ManagedPeriod> list() {
        List<StaffProfile> serving = serving();
        return periods.findTop200ByOrderByCreatedAtDesc().stream().map(x -> toManaged(x, rows(x, serving))).toList();
    }

    @Transactional
    public ManagedPeriod create(PeriodRequest req, User user) {
        DeclarationPeriod x = new DeclarationPeriod();
        apply(x, req);
        x.setCreatedBy(user.getUsername());
        x = periods.save(x);
        return toManaged(x, rows(x, serving()));
    }

    @Transactional
    public ManagedPeriod update(Long id, PeriodRequest req, User user) {
        DeclarationPeriod x = find(id);
        if (x.getStatus() == PeriodStatus.CLOSED) throw new IllegalArgumentException("A closed period cannot be changed");
        if (x.getStatus() == PeriodStatus.OPEN && !sameAudience(x, req)) {
            throw new IllegalArgumentException("Who the period is for cannot change once it is open");
        }
        apply(x, req);
        x.setUpdatedBy(user.getUsername());
        return toManaged(x, rows(x, serving()));
    }

    @Transactional
    public ManagedPeriod open(Long id, User user) {
        DeclarationPeriod x = find(id);
        if (x.getStatus() != PeriodStatus.DRAFT) throw new IllegalArgumentException("Only a draft period can be opened");
        if (x.getDeadline().isBefore(today())) throw new IllegalArgumentException("The deadline has already passed");
        x.setStatus(PeriodStatus.OPEN);
        x.setOpenedAt(clock.instant());
        x.setOpenedBy(displayName(user));
        if (!x.getOpensOn().isAfter(today())) sendOpenNotice(x);
        return toManaged(x, rows(x, serving()));
    }

    @Transactional
    public ManagedPeriod close(Long id, User user) {
        DeclarationPeriod x = find(id);
        if (x.getStatus() != PeriodStatus.OPEN) throw new IllegalArgumentException("Only an open period can be closed");
        x.setStatus(PeriodStatus.CLOSED);
        x.setClosedAt(clock.instant());
        x.setClosedBy(displayName(user));
        // Unsubmitted drafts are left as they are: staff can no longer submit them, and they are never shown to reviewers.
        return toManaged(x, rows(x, serving()));
    }

    @Transactional
    public void deleteDraft(Long id) {
        DeclarationPeriod x = find(id);
        if (x.getStatus() != PeriodStatus.DRAFT) throw new IllegalArgumentException("Only a draft period can be deleted");
        periods.delete(x);
    }

    // ---- compliance: who has declared ----

    @Transactional(readOnly = true)
    public Compliance compliance(Long id) {
        DeclarationPeriod x = find(id);
        List<ComplianceRow> rows = rows(x, serving());
        return new Compliance(toManaged(x, rows), rows);
    }

    /** The compliance list as a spreadsheet. Statuses only: what anyone declared is never exported. */
    @Transactional(readOnly = true)
    public byte[] complianceCsv(Long id, User viewer, String ipAddress) {
        Compliance c = compliance(id);
        audit.record(viewer.getUsername(), "EXPORT", "/api/declarations/periods/" + id + "/compliance.csv", 200, ipAddress);
        ManagedPeriod x = c.period();
        StringBuilder out = new StringBuilder("\uFEFF");
        line(out, "Declaration period", x.title());
        line(out, "For", x.audienceLabel());
        line(out, "Deadline", String.valueOf(x.deadline()));
        Counts n = x.counts();
        line(out, "Staff", String.valueOf(n.audience()));
        line(out, "Submitted on time", String.valueOf(n.submitted()));
        line(out, "Submitted late", String.valueOf(n.late()));
        line(out, "Not submitted", String.valueOf(n.notSubmitted()));
        line(out, "Reviewed", String.valueOf(n.reviewed()));
        line(out, "Flagged for follow-up", String.valueOf(n.followUp()));
        out.append("\r\n");
        line(out, "Staff", "Staff number", "Unit", "Status", "Submitted", "Version", "Review", "Reviewed by");
        for (ComplianceRow r : c.rows()) {
            line(out, r.staffName(), r.staffNumber(), r.unitName(), complianceLabel(r.status()),
                    r.submittedAt() == null ? "" : r.submittedAt().toString(),
                    r.version() == null ? "" : String.valueOf(r.version()),
                    r.reviewStatus() == null ? "" : reviewLabel(r.reviewStatus()), r.reviewedBy());
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Opens a submitted declaration (any version) for a reviewer, and records the view in the audit log. */
    @Transactional(readOnly = true)
    public DeclarationView view(Long declarationId, User viewer, String ipAddress) {
        Declaration d = findDeclaration(declarationId);
        if (d.getStatus() == DeclarationStatus.DRAFT) {
            // An unsubmitted draft belongs to the staff member alone.
            throw new NoSuchElementException("Declaration not found");
        }
        audit.record(viewer.getUsername(), "READ", "/api/declarations/" + declarationId + " (declaration of staff "
                + d.getStaffProfile().getStaffNumber() + ", version " + d.getVersion() + ")", 200, ipAddress);
        return toView(d);
    }

    @Transactional
    public DeclarationView markReviewed(Long declarationId, ReviewRequest req, User reviewer) {
        Declaration d = reviewable(declarationId, reviewer);
        d.setReviewStatus(ReviewStatus.REVIEWED);
        d.setReviewNote(blankToNull(req == null ? null : req.note()));
        d.setReviewedAt(clock.instant());
        d.setReviewedBy(displayName(reviewer));
        return toView(d);
    }

    @Transactional
    public DeclarationView flag(Long declarationId, FlagRequest req, User reviewer) {
        Declaration d = reviewable(declarationId, reviewer);
        d.setReviewStatus(ReviewStatus.FOLLOW_UP);
        d.setReviewNote(req.note().trim());
        d.setReviewedAt(clock.instant());
        d.setReviewedBy(displayName(reviewer));
        return toView(d);
    }

    // ---- reminders (daily job) ----

    /**
     * Sends the opening notice for periods whose start date has come, and a reminder on each of the configured days
     * before the deadline to staff who have not yet submitted. Returns how many people were notified.
     */
    @Transactional
    public int sendNotices() {
        LocalDate today = today();
        int sent = 0;
        List<StaffProfile> serving = null;
        for (DeclarationPeriod x : periods.findByStatusOrderByDeadlineAsc(PeriodStatus.OPEN)) {
            if (x.getOpensOn().isAfter(today)) continue;
            if (x.getOpenNoticeSentAt() == null) {
                sent += sendOpenNotice(x);
                continue;
            }
            Integer due = reminderDue(x, today);
            if (due == null) continue;
            if (serving == null) serving = serving();
            Set<Long> done = declarations.findByPeriod(x).stream()
                    .filter(d -> d.getStatus() != DeclarationStatus.DRAFT)
                    .map(d -> d.getStaffProfile().getId()).collect(Collectors.toSet());
            for (StaffProfile p : audience(x, serving)) {
                if (!done.contains(p.getId()) && notifyStaff(p, "Reminder: please submit your asset and interest declaration for \""
                        + x.getTitle() + "\" by " + x.getDeadline() + ".", LINK)) sent++;
            }
            x.setLastReminderDays(due);
        }
        return sent;
    }

    /** The reminder (in days before the deadline) that is due today and not yet sent, if any. */
    Integer reminderDue(DeclarationPeriod x, LocalDate today) {
        if (today.isAfter(x.getDeadline())) return null;
        long left = x.getDeadline().toEpochDay() - today.toEpochDay();
        Integer due = reminderDays.stream().filter(Objects::nonNull).filter(d -> d >= 0 && left <= d)
                .min(Comparator.naturalOrder()).orElse(null);
        if (due == null) return null;
        Integer last = x.getLastReminderDays();
        return last == null || due < last ? due : null;
    }

    private int sendOpenNotice(DeclarationPeriod x) {
        int sent = 0;
        for (StaffProfile p : audience(x, serving())) {
            if (notifyStaff(p, "Asset and interest declarations are open: \"" + x.getTitle() + "\". Please submit yours by "
                    + x.getDeadline() + ".", LINK)) sent++;
        }
        x.setOpenNoticeSentAt(clock.instant());
        return sent;
    }

    // ---- rules ----

    static boolean inAudience(DeclarationPeriod x, StaffProfile p) {
        if (p.getEmploymentStatus() == EmploymentStatus.SEPARATED) return false;
        Set<StaffCategory> categories = x.categories();
        return categories.isEmpty() || (p.getCategory() != null && categories.contains(p.getCategory()));
    }

    /** Refuses anything that looks like a bank account number. */
    static DeclarationContent clean(DeclarationContent c) {
        for (BankAccount a : c.bankAccounts()) {
            if (a.bankName() != null && ACCOUNT_NUMBER.matcher(a.bankName()).find()) {
                throw new IllegalArgumentException("Do not enter account numbers. Give only the account type and the bank's name.");
            }
        }
        return c;
    }

    private Declaration editableDraft(DeclarationPeriod period, StaffProfile p) {
        List<Declaration> versions = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(period, p);
        if (versions.isEmpty()) {
            return Declaration.builder().period(period).staffProfile(p).version(1).status(DeclarationStatus.DRAFT)
                    .content(write(DeclarationContent.empty())).build();
        }
        Declaration latest = versions.get(0);
        if (latest.getStatus() != DeclarationStatus.DRAFT) {
            throw new IllegalArgumentException("Your declaration has been submitted and can no longer be changed. Start an amendment instead.");
        }
        return latest;
    }

    private Declaration reviewable(Long id, User reviewer) {
        Declaration d = findDeclaration(id);
        if (d.getStatus() != DeclarationStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only the latest submitted version of a declaration can be reviewed");
        }
        User owner = d.getStaffProfile().getUser();
        if (owner != null && owner.getId() != null && owner.getId().equals(reviewer.getId())) {
            throw new AccessDeniedException("You cannot review your own declaration");
        }
        return d;
    }

    private boolean sameAudience(DeclarationPeriod x, PeriodRequest req) {
        DeclarationPeriod probe = new DeclarationPeriod();
        probe.setCategories(req.categories() == null ? List.of() : req.categories().stream().filter(Objects::nonNull).toList());
        return x.categories().equals(probe.categories());
    }

    private void apply(DeclarationPeriod x, PeriodRequest req) {
        if (req.deadline().isBefore(req.opensOn())) throw new IllegalArgumentException("The deadline is before the opening date");
        if (req.deadline().isBefore(today())) throw new IllegalArgumentException("The deadline has already passed");
        x.setTitle(req.title().trim());
        x.setInstructions(blankToNull(req.instructions()));
        x.setCategories(req.categories() == null ? List.of() : req.categories().stream().filter(Objects::nonNull).toList());
        x.setOpensOn(req.opensOn());
        if (!req.deadline().equals(x.getDeadline())) x.setLastReminderDays(null);
        x.setDeadline(req.deadline());
        x.setGiftThreshold(req.giftThreshold());
    }

    private List<StaffProfile> audience(DeclarationPeriod x, List<StaffProfile> serving) {
        return serving.stream().filter(p -> inAudience(x, p)).toList();
    }

    private List<StaffProfile> serving() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    private List<ComplianceRow> rows(DeclarationPeriod x, List<StaffProfile> serving) {
        Map<Long, List<Declaration>> byStaff = declarations.findByPeriod(x).stream()
                .collect(Collectors.groupingBy(d -> d.getStaffProfile().getId()));
        Map<Long, StaffProfile> people = new LinkedHashMap<>();
        audience(x, serving).forEach(p -> people.put(p.getId(), p));
        // Someone who declared and has since left or changed category still shows on the list.
        byStaff.values().forEach(list -> list.stream().filter(d -> d.getStatus() != DeclarationStatus.DRAFT).findFirst()
                .ifPresent(d -> people.putIfAbsent(d.getStaffProfile().getId(), d.getStaffProfile())));
        return people.values().stream()
                .map(p -> row(p, byStaff.getOrDefault(p.getId(), List.of())))
                .sorted(Comparator.comparing((ComplianceRow r) -> r.unitName() == null ? "" : r.unitName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(ComplianceRow::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static ComplianceRow row(StaffProfile p, List<Declaration> versions) {
        Optional<Declaration> current = versions.stream().filter(d -> d.getStatus() == DeclarationStatus.SUBMITTED).findFirst();
        Optional<Declaration> first = versions.stream().filter(d -> d.getStatus() != DeclarationStatus.DRAFT)
                .min(Comparator.comparingInt(Declaration::getVersion));
        boolean draft = versions.stream().anyMatch(d -> d.getStatus() == DeclarationStatus.DRAFT);
        ComplianceStatus status = first.isEmpty() ? ComplianceStatus.NOT_SUBMITTED
                : first.get().isLate() ? ComplianceStatus.LATE : ComplianceStatus.SUBMITTED;
        return new ComplianceRow(p.getId(), staffName(p), p.getStaffNumber(), unitName(p), status,
                current.map(Declaration::getId).orElse(null), current.map(Declaration::getVersion).orElse(null),
                current.map(Declaration::getSubmittedAt).orElse(null), draft,
                current.map(Declaration::getReviewStatus).orElse(null), current.map(Declaration::getReviewNote).orElse(null),
                current.map(Declaration::getReviewedBy).orElse(null));
    }

    private static Counts counts(List<ComplianceRow> rows) {
        int submitted = 0, late = 0, notSubmitted = 0, reviewed = 0, followUp = 0;
        for (ComplianceRow r : rows) {
            switch (r.status()) {
                case SUBMITTED -> submitted++;
                case LATE -> late++;
                case NOT_SUBMITTED -> notSubmitted++;
            }
            if (r.reviewStatus() == ReviewStatus.REVIEWED) reviewed++;
            if (r.reviewStatus() == ReviewStatus.FOLLOW_UP) followUp++;
        }
        return new Counts(rows.size(), submitted, late, notSubmitted, reviewed, followUp);
    }

    private ManagedPeriod toManaged(DeclarationPeriod x, List<ComplianceRow> rows) {
        LocalDate today = today();
        return new ManagedPeriod(x.getId(), x.getTitle(), x.getInstructions(), x.categories().stream().sorted().toList(),
                audienceLabel(x), x.getOpensOn(), x.getDeadline(), x.getGiftThreshold(), x.getStatus(), x.isLiveOn(today),
                x.isPastDeadlineOn(today), counts(rows));
    }

    private MyPeriod myPeriod(DeclarationPeriod x, List<Declaration> versions, LocalDate today) {
        List<Declaration> sorted = versions.stream().sorted(Comparator.comparingInt(Declaration::getVersion).reversed()).toList();
        Optional<Declaration> current = sorted.stream().filter(d -> d.getStatus() == DeclarationStatus.SUBMITTED).findFirst();
        Optional<Declaration> first = sorted.stream().filter(d -> d.getStatus() != DeclarationStatus.DRAFT)
                .min(Comparator.comparingInt(Declaration::getVersion));
        boolean draft = !sorted.isEmpty() && sorted.get(0).getStatus() == DeclarationStatus.DRAFT;
        MyStatus status = current.isEmpty() ? (draft ? MyStatus.DRAFT : MyStatus.NOT_STARTED)
                : draft ? MyStatus.AMENDING : MyStatus.SUBMITTED;
        int submittedVersions = (int) sorted.stream().filter(d -> d.getStatus() != DeclarationStatus.DRAFT).count();
        return new MyPeriod(x.getId(), x.getTitle(), x.getInstructions(), x.getOpensOn(), x.getDeadline(), x.getGiftThreshold(),
                x.isLiveOn(today), x.isPastDeadlineOn(today), status, current.map(Declaration::getSubmittedAt).orElse(null),
                submittedVersions, first.map(Declaration::isLate).orElse(false));
    }

    private MyDeclaration toMine(DeclarationPeriod period, List<Declaration> versions) {
        LocalDate today = today();
        MyPeriod m = myPeriod(period, versions, today);
        List<Declaration> sorted = versions.stream().sorted(Comparator.comparingInt(Declaration::getVersion).reversed()).toList();
        Declaration shown = sorted.isEmpty() ? null : sorted.get(0);
        boolean editable = period.isLiveOn(today) && (shown == null || shown.getStatus() == DeclarationStatus.DRAFT);
        return new MyDeclaration(m, shown == null ? null : shown.getId(), shown == null ? 1 : shown.getVersion(),
                shown == null ? DeclarationStatus.DRAFT : shown.getStatus(), editable,
                shown == null ? DeclarationContent.empty() : read(shown.getContent()), versionSummaries(sorted));
    }

    private DeclarationView toView(Declaration d) {
        StaffProfile p = d.getStaffProfile();
        List<Declaration> all = declarations.findByPeriodAndStaffProfileOrderByVersionDesc(d.getPeriod(), p);
        return new DeclarationView(d.getId(), d.getPeriod().getId(), d.getPeriod().getTitle(), d.getPeriod().getGiftThreshold(),
                p.getId(), staffName(p), p.getStaffNumber(), unitName(p), d.getVersion(), d.getStatus(), d.getSubmittedAt(),
                d.isLate(), d.getReviewStatus(), d.getReviewNote(), d.getReviewedAt(), d.getReviewedBy(), read(d.getContent()),
                versionSummaries(all.stream().filter(v -> v.getStatus() != DeclarationStatus.DRAFT).toList()));
    }

    private static List<VersionSummary> versionSummaries(List<Declaration> versions) {
        return versions.stream().map(v -> new VersionSummary(v.getId(), v.getVersion(), v.getStatus(), v.getSubmittedAt(), v.isLate()))
                .toList();
    }

    private static boolean needsAction(MyPeriod m) {
        return m.open() && m.status() != MyStatus.SUBMITTED;
    }

    static String audienceLabel(DeclarationPeriod x) {
        Set<StaffCategory> c = x.categories();
        if (c.isEmpty()) return "All serving staff";
        return c.stream().sorted().map(v -> v == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff")
                .collect(Collectors.joining(" and "));
    }

    static String complianceLabel(ComplianceStatus s) {
        return switch (s) {
            case SUBMITTED -> "Submitted";
            case LATE -> "Submitted late";
            case NOT_SUBMITTED -> "Not submitted";
        };
    }

    static String reviewLabel(ReviewStatus s) {
        return switch (s) {
            case PENDING -> "To review";
            case REVIEWED -> "Reviewed";
            case FOLLOW_UP -> "Follow-up";
        };
    }

    private boolean notifyStaff(StaffProfile p, String message, String link) {
        User u = p.getUser();
        if (u == null || !u.isEnabled()) return false;
        notifications.notify(u, message, link);
        return true;
    }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff record yet. Contact HR."));
    }

    private DeclarationPeriod livePeriodFor(Long id, StaffProfile p) {
        DeclarationPeriod x = find(id);
        if (!x.isLiveOn(today())) throw new IllegalArgumentException("This declaration period is not open");
        if (!inAudience(x, p)) throw new NoSuchElementException("Declaration period not found");
        return x;
    }

    private DeclarationPeriod find(Long id) {
        return periods.findById(id).orElseThrow(() -> new NoSuchElementException("Declaration period not found"));
    }

    private Declaration findDeclaration(Long id) {
        return declarations.findById(id).orElseThrow(() -> new NoSuchElementException("Declaration not found"));
    }

    private static String staffName(StaffProfile p) {
        return p.getUser() == null ? p.getStaffNumber() : displayName(p.getUser());
    }

    private static String unitName(StaffProfile p) {
        return p.getOrgUnit() == null ? null : p.getOrgUnit().getName();
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String write(DeclarationContent c) {
        try {
            return json.writeValueAsString(c);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private DeclarationContent read(String text) {
        try {
            return json.readValue(text, DeclarationContent.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void line(StringBuilder out, String... cells) {
        out.append(Arrays.stream(cells).map(DeclarationService::csvCell).collect(Collectors.joining(","))).append("\r\n");
    }

    /** Quotes a cell, and stops a spreadsheet from treating text that starts with = + - @ as a formula. */
    static String csvCell(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?")) v = "'" + v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
