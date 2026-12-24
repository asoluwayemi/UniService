package com.uniservice.verification.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.announcements.service.AnnouncementService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.documents.entity.DocumentType;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.profilechange.dto.ProfileChangeDtos.ChangeRequestResponse;
import com.uniservice.profilechange.dto.ProfileChangeDtos.CreateChangeRequest;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.service.ProfileChangeService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.verification.dto.VerificationDtos.*;
import com.uniservice.verification.entity.*;
import com.uniservice.verification.repository.SalaryHoldRepository;
import com.uniservice.verification.repository.VerificationExerciseRepository;
import com.uniservice.verification.repository.VerificationSubmissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Staff verification exercises. Staff confirm or correct their key details and confirm their documents are on file;
 * corrections become profile change requests, so the record only changes once HR approves them. HR accepts or
 * queries each submission, sees who has not verified ("possible ghost workers") and can hold their salary, which
 * payroll respects (see {@link SalaryHoldPayrollCheck}) until the person is verified or HR lifts the hold.
 */
@Service
@RequiredArgsConstructor
public class VerificationService {

    public static final String MANAGE = "VERIFICATION_MANAGE";
    static final String LINK = "/verification";
    static final String MANAGE_LINK = "/verification/manage";
    /** Days before the close date that the reminder goes out. */
    static final int REMINDER_DAYS = 3;
    private static final TypeReference<LinkedHashMap<String, Map<String, String>>> NESTED = new TypeReference<>() {};

    /** The details staff verify, in the order they are shown, each corrected as one profile change request. */
    static final List<ChangeType> DETAIL_TYPES = List.of(ChangeType.LEGAL_NAME, ChangeType.STAFF_NUMBER,
            ChangeType.GRADE_STEP, ChangeType.ORG_UNIT, ChangeType.BANK_DETAILS, ChangeType.DATE_OF_BIRTH,
            ChangeType.FIRST_APPOINTMENT);

    private static final Map<String, String> FIELD_LABELS = Map.ofEntries(
            Map.entry("firstName", "First name"), Map.entry("lastName", "Last name"),
            Map.entry("staffNumber", "Staff number"), Map.entry("gradeLevel", "Grade level"),
            Map.entry("gradeStep", "Step"), Map.entry("orgUnitCode", "Unit"),
            Map.entry("bankName", "Bank name"), Map.entry("bankAccountName", "Account name"),
            Map.entry("bankAccountNumber", "Account number"), Map.entry("dateOfBirth", "Date of birth"),
            Map.entry("dateOfFirstAppointment", "Date of first appointment"));

    private final VerificationExerciseRepository exercises;
    private final VerificationSubmissionRepository submissions;
    private final SalaryHoldRepository holds;
    private final StaffProfileRepository staffProfiles;
    private final StaffDocumentRepository documents;
    private final OrgUnitRepository orgUnits;
    private final ProfileChangeService profileChanges;
    private final NotificationService notifications;
    private final ObjectMapper json;
    private final Clock clock;

    // ---- staff ----

    /** Live exercises the person is part of, those still to do first. */
    @Transactional(readOnly = true)
    public List<MyExercise> mine(User user) {
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        if (profile.isEmpty()) return List.of();
        StaffProfile p = profile.get();
        LocalDate today = today();
        Map<Long, VerificationSubmission> mineByExercise = submissions.findByStaffProfile(p).stream()
                .collect(Collectors.toMap(s -> s.getExercise().getId(), Function.identity(), (a, b) -> a));
        boolean held = holds.findFirstByStaffProfileAndLiftedAtIsNull(p).isPresent();
        return exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN).stream()
                .filter(e -> e.isLiveOn(today) && inAudience(e, p))
                .map(e -> {
                    VerificationSubmission s = mineByExercise.get(e.getId());
                    return new MyExercise(e.getId(), e.getTitle(), e.getInstructions(), e.getOpensOn(), e.getClosesOn(),
                            e.isPastCloseOn(today), statusOf(s), s == null ? null : s.getSubmittedAt(),
                            s == null || s.getStatus() != SubmissionStatus.QUERIED ? null : s.getQueryNote(),
                            s == null ? null : s.getAcceptedAt(), held);
                })
                .sorted(Comparator.comparing((MyExercise m) -> !needsAction(m.status())).thenComparing(MyExercise::closesOn))
                .toList();
    }

    @Transactional(readOnly = true)
    public VerificationForm form(Long id, User user) {
        StaffProfile p = myProfile(user);
        VerificationExercise e = liveExerciseFor(id, p);
        VerificationSubmission s = submissions.findByExerciseAndStaffProfile(e, p).orElse(null);
        List<DetailGroup> details = DETAIL_TYPES.stream().map(t -> detailGroup(p, t)).toList();
        return new VerificationForm(e.getId(), e.getTitle(), e.getInstructions(), e.getClosesOn(),
                e.isPastCloseOn(today()), statusOf(s),
                s == null || s.getStatus() != SubmissionStatus.QUERIED ? null : s.getQueryNote(),
                details, documentChecks(e, p), activeUnits());
    }

    @Transactional
    public MyExercise submit(Long id, SubmitRequest req, User user) {
        StaffProfile p = myProfile(user);
        VerificationExercise e = liveExerciseFor(id, p);
        VerificationSubmission s = submissions.findByExerciseAndStaffProfile(e, p).orElse(null);
        if (s != null && s.getStatus() != SubmissionStatus.QUERIED) {
            throw new IllegalArgumentException(s.getStatus() == SubmissionStatus.ACCEPTED
                    ? "HR has already verified you for this exercise"
                    : "You have already submitted; HR will review it");
        }
        if (!req.documentsConfirmed()) {
            throw new IllegalArgumentException("Please confirm your documents on file before you submit");
        }
        Map<ChangeType, Map<String, String>> corrections = req.corrections() == null ? Map.of() : req.corrections();
        for (ChangeType t : corrections.keySet()) {
            if (!DETAIL_TYPES.contains(t)) throw new IllegalArgumentException(t.label() + " is not part of this verification");
            if (profileChanges.hasPending(p, t)) {
                throw new IllegalArgumentException("A change to your " + t.label().toLowerCase()
                        + " is already waiting for HR, so leave it as it is here");
            }
        }

        String note = blankToNull(req.note());
        String reason = "Correction from the staff verification exercise \"" + e.getTitle() + "\""
                + (note == null ? "" : ": " + note);
        if (reason.length() > 1000) reason = reason.substring(0, 1000);
        Map<String, Map<String, String>> asked = new LinkedHashMap<>();
        List<Long> requestIds = new ArrayList<>();
        for (ChangeType t : DETAIL_TYPES) {
            Map<String, String> given = corrections.get(t);
            if (given == null || given.isEmpty()) continue;
            // Fill in the fields the person left alone, so a change to one field of a group keeps the others.
            Map<String, String> values = new LinkedHashMap<>(profileChanges.currentValues(p, t));
            given.forEach((k, v) -> { if (v != null && !v.isBlank()) values.put(k, v); });
            values.replaceAll((k, v) -> v == null ? "" : v);
            ChangeRequestResponse created = profileChanges.create(user, new CreateChangeRequest(t, values, reason));
            requestIds.add(created.id());
            asked.put(t.name(), created.requestedValues());
        }

        Instant now = clock.instant();
        if (s == null) s = VerificationSubmission.builder().exercise(e).staffProfile(p).build();
        s.setStatus(SubmissionStatus.SUBMITTED);
        s.setSubmittedAt(now);
        s.setConfirmedDetails(write(snapshot(p)));
        s.setCorrections(asked.isEmpty() ? null : write(asked));
        s.setChangeRequestIds(joinIds(mergeIds(s.getChangeRequestIds(), requestIds)));
        s.setDocumentsConfirmed(true);
        s.setMissingDocuments(joinTypes(documentChecks(e, p).stream().filter(d -> !d.onFile()).map(DocumentCheck::type).toList()));
        s.setStaffNote(note);
        s.setQueryNote(null);
        s.setQueriedAt(null);
        s.setQueriedBy(null);
        s.setUpdatedBy(user.getUsername());
        submissions.save(s);
        return new MyExercise(e.getId(), e.getTitle(), e.getInstructions(), e.getOpensOn(), e.getClosesOn(),
                e.isPastCloseOn(today()), RowStatus.SUBMITTED, now, null, null,
                holds.findFirstByStaffProfileAndLiftedAtIsNull(p).isPresent());
    }

    /** Items for the dashboard's "Waiting for you" list. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        List<PendingAction> out = new ArrayList<>();
        for (MyExercise m : mine(user)) {
            if (m.status() == RowStatus.QUERIED) {
                out.add(PendingAction.item("Verification", "HR queried your verification: " + m.title(),
                        m.queryNote() == null ? "Please check and submit again" : m.queryNote(), LINK, m.closesOn(), today));
            } else if (m.status() == RowStatus.NOT_STARTED) {
                out.add(PendingAction.item("Verification", "Verify your details: " + m.title(),
                        "Confirm your record and documents by " + m.closesOn(), LINK, m.closesOn(), today));
            }
        }
        if (authorities.contains(MANAGE)) {
            long toReview = exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN).stream()
                    .flatMap(e -> submissions.findByExercise(e).stream())
                    .filter(s -> s.getStatus() == SubmissionStatus.SUBMITTED)
                    .count();
            if (toReview > 0) out.add(PendingAction.queue("Verification", "Verification submissions to review", MANAGE_LINK, toReview));
        }
        return out;
    }

    // ---- HR: exercises ----

    @Transactional(readOnly = true)
    public List<UnitOption> units() { return activeUnits(); }

    @Transactional(readOnly = true)
    public List<ManagedExercise> list() {
        List<StaffProfile> serving = serving();
        return exercises.findTop200ByOrderByCreatedAtDesc().stream()
                .map(e -> toManaged(e, e.getStatus() == ExerciseStatus.DRAFT ? null : rows(e, serving)))
                .toList();
    }

    @Transactional
    public ManagedExercise create(ExerciseRequest req, User user) {
        VerificationExercise e = new VerificationExercise();
        apply(e, req);
        e.setCreatedBy(user.getUsername());
        e = exercises.save(e);
        if (req.open()) open(e, user);
        return toManaged(e, e.getStatus() == ExerciseStatus.DRAFT ? null : rows(e, serving()));
    }

    @Transactional
    public ManagedExercise update(Long id, ExerciseRequest req, User user) {
        VerificationExercise e = find(id);
        if (e.getStatus() != ExerciseStatus.DRAFT) {
            throw new IllegalArgumentException("Only a draft can be changed");
        }
        apply(e, req);
        e.setUpdatedBy(user.getUsername());
        if (req.open()) open(e, user);
        return toManaged(e, e.getStatus() == ExerciseStatus.DRAFT ? null : rows(e, serving()));
    }

    @Transactional
    public ManagedExercise open(Long id, User user) {
        VerificationExercise e = find(id);
        if (e.getStatus() != ExerciseStatus.DRAFT) throw new IllegalArgumentException("Only a draft can be opened");
        if (e.getClosesOn().isBefore(today())) throw new IllegalArgumentException("The close date has already passed");
        open(e, user);
        return toManaged(e, rows(e, serving()));
    }

    private void open(VerificationExercise e, User user) {
        e.setStatus(ExerciseStatus.OPEN);
        e.setOpenedAt(clock.instant());
        e.setOpenedBy(displayName(user));
        if (!e.getOpensOn().isAfter(today())) sendOpenNotice(e);
    }

    @Transactional
    public ManagedExercise close(Long id, User user) {
        VerificationExercise e = find(id);
        if (e.getStatus() != ExerciseStatus.OPEN) throw new IllegalArgumentException("Only an open exercise can be closed");
        e.setStatus(ExerciseStatus.CLOSED);
        e.setClosedAt(clock.instant());
        e.setClosedBy(displayName(user));
        return toManaged(e, rows(e, serving()));
    }

    @Transactional
    public void deleteDraft(Long id) {
        VerificationExercise e = find(id);
        if (e.getStatus() != ExerciseStatus.DRAFT) throw new IllegalArgumentException("Only a draft can be deleted");
        exercises.delete(e);
    }

    // ---- HR: progress and review ----

    @Transactional(readOnly = true)
    public Progress progress(Long id) {
        VerificationExercise e = find(id);
        List<SubmissionRow> rows = rows(e, serving());
        Map<String, List<SubmissionRow>> byUnit = rows.stream()
                .collect(Collectors.groupingBy(r -> r.unitName() == null ? "No unit" : r.unitName(), TreeMap::new, Collectors.toList()));
        Map<String, Long> unitIds = new HashMap<>();
        for (StaffProfile p : serving()) {
            if (p.getOrgUnit() != null) unitIds.putIfAbsent(p.getOrgUnit().getName(), p.getOrgUnit().getId());
        }
        List<UnitProgress> units = byUnit.entrySet().stream()
                .map(x -> new UnitProgress(unitIds.get(x.getKey()), x.getKey(), counts(x.getValue())))
                .toList();
        return new Progress(toManaged(e, rows), units, rows);
    }

    @Transactional
    public SubmissionRow query(Long submissionId, QueryRequest req, User reviewer) {
        VerificationSubmission s = findSubmission(submissionId);
        if (s.getStatus() != SubmissionStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only a submission waiting for review can be queried");
        }
        requireIndependent(s, reviewer);
        if (req.note() == null || req.note().isBlank()) {
            throw new IllegalArgumentException("Say what needs putting right, so the staff member can fix it");
        }
        s.setStatus(SubmissionStatus.QUERIED);
        s.setQueryNote(req.note().trim());
        s.setQueriedAt(clock.instant());
        s.setQueriedBy(displayName(reviewer));
        submissions.save(s);
        notifyStaff(s.getStaffProfile(), "HR queried your verification for \"" + s.getExercise().getTitle() + "\": "
                + req.note().trim(), LINK);
        return row(s.getStaffProfile(), s, activeHolds());
    }

    @Transactional
    public SubmissionRow accept(Long submissionId, AcceptRequest req, User reviewer) {
        VerificationSubmission s = findSubmission(submissionId);
        if (s.getStatus() != SubmissionStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only a submission waiting for review can be accepted");
        }
        requireIndependent(s, reviewer);
        Instant now = clock.instant();
        s.setStatus(SubmissionStatus.ACCEPTED);
        s.setAcceptedAt(now);
        s.setAcceptedBy(displayName(reviewer));
        submissions.save(s);
        boolean lifted = holds.findFirstByStaffProfileAndLiftedAtIsNull(s.getStaffProfile()).map(h -> {
            h.setLiftedAt(now);
            h.setLiftedBy(displayName(reviewer));
            h.setLiftNote("Verified in \"" + s.getExercise().getTitle() + "\""
                    + (blankToNull(req == null ? null : req.comment()) == null ? "" : ": " + req.comment().trim()));
            holds.save(h);
            return true;
        }).orElse(false);
        notifyStaff(s.getStaffProfile(), "You are verified for \"" + s.getExercise().getTitle() + "\"."
                + (lifted ? " The hold on your salary is lifted and you will be paid from the next payroll." : ""), LINK);
        return row(s.getStaffProfile(), s, activeHolds());
    }

    /** Staff in the audience who have not verified: no submission, or a query they have not answered. */
    @Transactional(readOnly = true)
    public List<SubmissionRow> unverified(Long id) {
        VerificationExercise e = find(id);
        return rows(e, serving()).stream()
                .filter(r -> r.status() == RowStatus.NOT_STARTED || r.status() == RowStatus.QUERIED)
                .toList();
    }

    /** Holds the salary of staff who did not verify by the close date. Staff already held are counted, not held twice. */
    @Transactional
    public HoldResult holdSalary(Long id, HoldRequest req, User actor) {
        VerificationExercise e = find(id);
        if (e.getStatus() == ExerciseStatus.DRAFT) throw new IllegalArgumentException("This exercise has not been opened");
        if (!e.isPastCloseOn(today())) {
            throw new IllegalArgumentException("Salaries can only be held after the close date (" + e.getClosesOn() + ")");
        }
        Map<Long, SubmissionRow> candidates = unverified(id).stream()
                .collect(Collectors.toMap(SubmissionRow::staffProfileId, Function.identity()));
        int held = 0, already = 0;
        Instant now = clock.instant();
        String note = blankToNull(req.note());
        for (Long staffId : new LinkedHashSet<>(req.staffProfileIds())) {
            if (!candidates.containsKey(staffId)) {
                throw new IllegalArgumentException("Only staff who have not verified in this exercise can have their salary held");
            }
            StaffProfile p = staffProfiles.findById(staffId).orElseThrow(() -> new NoSuchElementException("Staff not found"));
            if (holds.findFirstByStaffProfileAndLiftedAtIsNull(p).isPresent()) {
                already++;
                continue;
            }
            String reason = "Salary held pending verification: not verified in \"" + e.getTitle() + "\" by "
                    + e.getClosesOn() + (note == null ? "" : " (" + note + ")");
            holds.save(SalaryHold.builder().staffProfile(p).exercise(e).reason(reason.length() > 500 ? reason.substring(0, 500) : reason)
                    .placedAt(now).placedBy(displayName(actor)).build());
            notifyStaff(p, "Your salary is on hold because you have not completed the staff verification \""
                    + e.getTitle() + "\". Complete it or contact HR to have the hold lifted.", LINK);
            held++;
        }
        return new HoldResult(held, already);
    }

    @Transactional(readOnly = true)
    public List<ActiveHold> listHolds() {
        return holds.findByLiftedAtIsNullOrderByPlacedAtAsc().stream().map(h -> {
            StaffProfile p = h.getStaffProfile();
            return new ActiveHold(h.getId(), p.getId(), staffName(p), p.getStaffNumber(),
                    p.getOrgUnit() == null ? null : p.getOrgUnit().getName(),
                    h.getExercise() == null ? null : h.getExercise().getId(),
                    h.getExercise() == null ? null : h.getExercise().getTitle(), h.getReason(), h.getPlacedAt(), h.getPlacedBy());
        }).toList();
    }

    /** HR lifts a hold by hand, for example when the person has been seen in person. */
    @Transactional
    public void liftHold(Long holdId, LiftRequest req, User actor) {
        SalaryHold h = holds.findById(holdId).orElseThrow(() -> new NoSuchElementException("Salary hold not found"));
        if (!h.isActive()) throw new IllegalArgumentException("This hold was already lifted");
        if (req.note() == null || req.note().isBlank()) throw new IllegalArgumentException("Say why the hold is lifted");
        h.setLiftedAt(clock.instant());
        h.setLiftedBy(displayName(actor));
        h.setLiftNote(req.note().trim());
        holds.save(h);
        notifyStaff(h.getStaffProfile(), "The hold on your salary is lifted. You will be paid from the next payroll.", LINK);
    }

    /** Why payroll must leave this person out, or empty. */
    @Transactional(readOnly = true)
    public Optional<String> holdReason(StaffProfile staff) {
        return holds.findFirstByStaffProfileAndLiftedAtIsNull(staff)
                .map(h -> h.getReason() + " (held on " + LocalDate.ofInstant(h.getPlacedAt(), clock.getZone()) + " by " + h.getPlacedBy() + ")");
    }

    // ---- CSV ----

    @Transactional(readOnly = true)
    public byte[] resultsCsv(Long id) {
        Progress p = progress(id);
        StringBuilder out = new StringBuilder("\uFEFF");
        ManagedExercise e = p.exercise();
        line(out, "Verification exercise", e.title());
        line(out, "For", e.audienceLabel());
        line(out, "Open", e.opensOn() + " to " + e.closesOn());
        Counts c = e.counts();
        line(out, "Staff", String.valueOf(c.audience()));
        line(out, "Verified", String.valueOf(c.verified()));
        line(out, "Awaiting review", String.valueOf(c.awaitingReview()));
        line(out, "Queried", String.valueOf(c.queried()));
        line(out, "Not yet", String.valueOf(c.notYet()));
        out.append("\r\n");
        line(out, "Staff", "Staff number", "Unit", "Status", "Submitted", "Corrections", "Change requests",
                "Missing documents", "Staff note", "HR query", "Accepted by", "Salary held");
        for (SubmissionRow r : p.rows()) {
            line(out, r.staffName(), r.staffNumber(), r.unitName(), statusLabel(r.status()),
                    r.submittedAt() == null ? "" : r.submittedAt().toString(), String.join("; ", r.corrections()),
                    r.changeRequestIds().stream().map(String::valueOf).collect(Collectors.joining("; ")),
                    r.missingDocuments().stream().map(VerificationService::documentLabel).collect(Collectors.joining("; ")),
                    r.staffNote(), r.queryNote(), r.acceptedBy(), r.salaryHeld() ? "Yes" : "No");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---- notices (daily job) ----

    /**
     * Sends the opening notice for exercises whose start date has come, and the reminder {@link #REMINDER_DAYS} days
     * before the close date to those who have still to verify. Returns how many people were notified.
     */
    @Transactional
    public int sendNotices() {
        LocalDate today = today();
        int sent = 0;
        for (VerificationExercise e : exercises.findByStatusOrderByClosesOnAsc(ExerciseStatus.OPEN)) {
            if (e.getOpenNoticeSentAt() == null && !e.getOpensOn().isAfter(today)) {
                sent += sendOpenNotice(e);
            }
            if (e.getClosingReminderSentAt() == null && !today.isBefore(e.getClosesOn().minusDays(REMINDER_DAYS))
                    && !today.isAfter(e.getClosesOn()) && !e.getOpensOn().isAfter(today)) {
                Set<Long> done = submissions.findByExercise(e).stream()
                        .filter(s -> s.getStatus() != SubmissionStatus.QUERIED)
                        .map(s -> s.getStaffProfile().getId()).collect(Collectors.toSet());
                for (StaffProfile p : audience(e, serving())) {
                    if (!done.contains(p.getId()) && notifyStaff(p, "Reminder: please verify your details for \""
                            + e.getTitle() + "\" by " + e.getClosesOn() + ".", LINK)) sent++;
                }
                e.setClosingReminderSentAt(clock.instant());
            }
        }
        return sent;
    }

    private int sendOpenNotice(VerificationExercise e) {
        int sent = 0;
        for (StaffProfile p : audience(e, serving())) {
            if (notifyStaff(p, "Staff verification \"" + e.getTitle() + "\" is open. Please confirm your details by "
                    + e.getClosesOn() + ".", LINK)) sent++;
        }
        e.setOpenNoticeSentAt(clock.instant());
        return sent;
    }

    // ---- rules ----

    static boolean inAudience(VerificationExercise e, StaffProfile p) {
        return p.getEmploymentStatus() != EmploymentStatus.SEPARATED
                && AnnouncementService.reaches(e.getAudienceCategory(), e.getUnits(), Optional.of(p));
    }

    private List<StaffProfile> audience(VerificationExercise e, List<StaffProfile> serving) {
        return serving.stream().filter(p -> inAudience(e, p)).toList();
    }

    private List<StaffProfile> serving() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
    }

    private List<SubmissionRow> rows(VerificationExercise e, List<StaffProfile> serving) {
        Map<Long, VerificationSubmission> byStaff = submissions.findByExercise(e).stream()
                .collect(Collectors.toMap(s -> s.getStaffProfile().getId(), Function.identity(), (a, b) -> a));
        Set<Long> held = activeHolds();
        return audience(e, serving).stream()
                .map(p -> row(p, byStaff.get(p.getId()), held))
                .sorted(Comparator.comparing((SubmissionRow r) -> r.unitName() == null ? "" : r.unitName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(SubmissionRow::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Set<Long> activeHolds() {
        return holds.findByLiftedAtIsNullOrderByPlacedAtAsc().stream().map(h -> h.getStaffProfile().getId()).collect(Collectors.toSet());
    }

    private SubmissionRow row(StaffProfile p, VerificationSubmission s, Set<Long> held) {
        List<String> corrections = new ArrayList<>();
        if (s != null && s.getCorrections() != null) {
            readNested(s.getCorrections()).forEach((type, values) -> corrections.add(ChangeType.valueOf(type).label() + ": "
                    + values.entrySet().stream().map(x -> FIELD_LABELS.getOrDefault(x.getKey(), x.getKey()) + " " + x.getValue())
                    .collect(Collectors.joining(", "))));
        }
        return new SubmissionRow(p.getId(), staffName(p), p.getStaffNumber(), p.getOrgUnit() == null ? null : p.getOrgUnit().getName(),
                statusOf(s), s == null ? null : s.getId(), s == null ? null : s.getSubmittedAt(), corrections,
                s == null ? List.of() : splitIds(s.getChangeRequestIds()),
                s == null ? List.of() : splitTypes(s.getMissingDocuments()),
                s == null ? null : s.getStaffNote(), s == null ? null : s.getQueryNote(),
                s == null ? null : s.getAcceptedAt(), s == null ? null : s.getAcceptedBy(), held.contains(p.getId()));
    }

    private static Counts counts(List<SubmissionRow> rows) {
        Map<RowStatus, Long> by = rows.stream().collect(Collectors.groupingBy(SubmissionRow::status, Collectors.counting()));
        return new Counts(rows.size(), by.getOrDefault(RowStatus.ACCEPTED, 0L), by.getOrDefault(RowStatus.SUBMITTED, 0L),
                by.getOrDefault(RowStatus.QUERIED, 0L), by.getOrDefault(RowStatus.NOT_STARTED, 0L));
    }

    private ManagedExercise toManaged(VerificationExercise e, List<SubmissionRow> rows) {
        LocalDate today = today();
        List<UnitOption> units = e.getUnits().stream().map(VerificationService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        return new ManagedExercise(e.getId(), e.getTitle(), e.getInstructions(), e.getAudienceCategory(), units,
                audienceLabel(e), e.getOpensOn(), e.getClosesOn(), e.requiredDocumentTypes(), e.getStatus(),
                e.isLiveOn(today), e.isPastCloseOn(today), e.getOpenedAt(), e.getOpenedBy(), e.getClosedAt(), e.getClosedBy(),
                rows == null ? new Counts(audience(e, serving()).size(), 0, 0, 0, 0) : counts(rows));
    }

    private void apply(VerificationExercise e, ExerciseRequest req) {
        if (req.closesOn().isBefore(req.opensOn())) throw new IllegalArgumentException("The close date is before the open date");
        if (req.closesOn().isBefore(today())) throw new IllegalArgumentException("The close date has already passed");
        List<Long> ids = req.unitIds() == null ? List.of() : req.unitIds().stream().filter(Objects::nonNull).distinct().toList();
        List<OrgUnit> units = ids.isEmpty() ? List.of() : orgUnits.findAllById(ids);
        if (units.size() != ids.size()) throw new IllegalArgumentException("One of the chosen units no longer exists");
        e.setTitle(req.title().trim());
        e.setInstructions(blankToNull(req.instructions()));
        e.setAudienceCategory(req.audienceCategory());
        e.setUnits(new HashSet<>(units));
        e.setOpensOn(req.opensOn());
        e.setClosesOn(req.closesOn());
        e.setRequiredDocumentTypes(req.requiredDocuments() == null ? List.of()
                : req.requiredDocuments().stream().filter(Objects::nonNull).toList());
    }

    private DetailGroup detailGroup(StaffProfile p, ChangeType t) {
        Map<String, String> values = profileChanges.currentValues(p, t);
        List<DetailField> fields = values.entrySet().stream()
                .map(x -> new DetailField(x.getKey(), FIELD_LABELS.getOrDefault(x.getKey(), x.getKey()), x.getValue()))
                .toList();
        String display = switch (t) {
            case ORG_UNIT -> p.getOrgUnit() == null ? null : p.getOrgUnit().getName();
            case GRADE_STEP -> p.getGradeLevel() == null ? null
                    : "Grade level " + p.getGradeLevel() + (p.getGradeStep() == null ? "" : ", step " + p.getGradeStep());
            default -> values.values().stream().filter(v -> v != null && !v.isBlank()).collect(Collectors.joining(" · "));
        };
        return new DetailGroup(t, t.label(), fields, display == null || display.isBlank() ? null : display,
                profileChanges.hasPending(p, t));
    }

    private List<DocumentCheck> documentChecks(VerificationExercise e, StaffProfile p) {
        LocalDate today = today();
        Map<DocumentType, List<String>> onFile = documents.findByStaffProfileOrderByCreatedAtDesc(p).stream()
                .filter(d -> d.getExpiryDate() == null || !d.getExpiryDate().isBefore(today))
                .collect(Collectors.groupingBy(StaffDocument::getDocType, () -> new EnumMap<>(DocumentType.class),
                        Collectors.mapping(StaffDocument::getTitle, Collectors.toList())));
        return e.requiredDocumentTypes().stream()
                .map(t -> new DocumentCheck(t, documentLabel(t), onFile.containsKey(t), onFile.getOrDefault(t, List.of())))
                .toList();
    }

    private Map<String, String> snapshot(StaffProfile p) {
        Map<String, String> out = new LinkedHashMap<>();
        for (ChangeType t : DETAIL_TYPES) out.putAll(profileChanges.currentValues(p, t));
        return out;
    }

    private List<UnitOption> activeUnits() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream().map(VerificationService::unitOption)
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static void requireIndependent(VerificationSubmission s, User reviewer) {
        User owner = s.getStaffProfile().getUser();
        if (owner != null && Objects.equals(owner.getId(), reviewer.getId())) {
            throw new AccessDeniedException("Someone else in HR must review your own verification");
        }
    }

    private static boolean needsAction(RowStatus s) {
        return s == RowStatus.NOT_STARTED || s == RowStatus.QUERIED;
    }

    private static RowStatus statusOf(VerificationSubmission s) {
        if (s == null) return RowStatus.NOT_STARTED;
        return switch (s.getStatus()) {
            case SUBMITTED -> RowStatus.SUBMITTED;
            case QUERIED -> RowStatus.QUERIED;
            case ACCEPTED -> RowStatus.ACCEPTED;
        };
    }

    static String statusLabel(RowStatus s) {
        return switch (s) {
            case NOT_STARTED -> "Not yet";
            case SUBMITTED -> "Awaiting review";
            case QUERIED -> "Queried";
            case ACCEPTED -> "Verified";
        };
    }

    static String documentLabel(DocumentType t) {
        return switch (t) {
            case APPOINTMENT_LETTER -> "Appointment letter";
            case CONTRACT -> "Contract";
            case CERTIFICATE -> "Certificate";
            case IDENTIFICATION -> "Identification";
            case MEDICAL -> "Medical";
            case OTHER -> "Other";
        };
    }

    static String audienceLabel(VerificationExercise e) {
        String who = e.getAudienceCategory() == null ? "All serving staff"
                : e.getAudienceCategory() == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff";
        if (e.getUnits().isEmpty()) return who;
        return who + " in " + e.getUnits().stream().map(OrgUnit::getName).sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.joining(", "));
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

    private VerificationExercise liveExerciseFor(Long id, StaffProfile p) {
        VerificationExercise e = find(id);
        if (!e.isLiveOn(today()) || !inAudience(e, p)) throw new NoSuchElementException("Verification exercise not found");
        return e;
    }

    private VerificationExercise find(Long id) {
        return exercises.findById(id).orElseThrow(() -> new NoSuchElementException("Verification exercise not found"));
    }

    private VerificationSubmission findSubmission(Long id) {
        return submissions.findById(id).orElseThrow(() -> new NoSuchElementException("Submission not found"));
    }

    private static UnitOption unitOption(OrgUnit u) {
        return new UnitOption(u.getId(), u.getName(), u.getCode(), u.getType() == null ? null : u.getType().name());
    }

    private static String staffName(StaffProfile p) {
        return p.getUser() == null ? p.getStaffNumber() : displayName(p.getUser());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static List<Long> mergeIds(String existing, List<Long> more) {
        List<Long> out = new ArrayList<>(splitIds(existing));
        more.stream().filter(id -> !out.contains(id)).forEach(out::add);
        return out;
    }

    private static List<Long> splitIds(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).map(Long::valueOf).toList();
    }

    private static String joinIds(List<Long> ids) {
        return ids.isEmpty() ? null : ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<DocumentType> splitTypes(String s) {
        if (s == null || s.isBlank()) return List.of();
        return Arrays.stream(s.split(",")).map(String::trim).filter(x -> !x.isEmpty()).map(DocumentType::valueOf).toList();
    }

    private static String joinTypes(List<DocumentType> types) {
        return types.isEmpty() ? null : types.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Map<String, Map<String, String>> readNested(String text) {
        try {
            return json.readValue(text, NESTED);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void line(StringBuilder out, String... cells) {
        out.append(Arrays.stream(cells).map(VerificationService::csvCell).collect(Collectors.joining(","))).append("\r\n");
    }

    /** Quotes a cell, and stops a spreadsheet from treating text that starts with = + - @ as a formula. */
    static String csvCell(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?")) v = "'" + v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
