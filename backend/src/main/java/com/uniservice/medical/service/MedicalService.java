package com.uniservice.medical.service;

import com.uniservice.audit.service.AuditService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.leave.service.LeaveRequestService;
import com.uniservice.medical.dto.MedicalDtos.*;
import com.uniservice.medical.entity.*;
import com.uniservice.medical.repository.*;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Staff medical records. Who sees what is decided here, not in the pages: medical staff see everything, HR sees
 * outcomes, dates and insurance but never clinical notes or sick-note reasons, and staff see only their own records.
 * Every time someone opens another person's medical file it is written to the audit log.
 */
@Service
@RequiredArgsConstructor
public class MedicalService {

    /** How far ahead a fitness check counts as "due". */
    public static final int DUE_SOON_DAYS = 30;
    public static final String SICK_LEAVE_LABEL = "Sick leave";
    static final String MEDICAL_ROLE = "MEDICAL_OFFICER";
    static final String HR_ROLE = "HR_ADMIN";

    private final FitnessCheckRepository checks;
    private final SickNoteRepository sickNotes;
    private final HealthInsuranceEnrolmentRepository enrolments;
    private final DependantChangeRequestRepository dependantRequests;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final LeaveRequestService leave;
    private final AuditService audit;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff: my health ----

    @Transactional(readOnly = true)
    public MedicalFile mine(User user) {
        // The owner sees their own record in full; no audit entry is needed for that.
        return file(myProfile(user), true);
    }

    @Transactional
    public DependantChangeResponse requestAddDependant(User user, DependantInput input) {
        StaffProfile me = myProfile(user);
        HealthInsuranceEnrolment enrolment = myEnrolment(me);
        checkBirthDate(input.dateOfBirth());
        checkDependantLimit(enrolment, input, true);
        DependantChangeRequest r = dependantRequests.save(DependantChangeRequest.builder()
                .staffProfile(me).enrolment(enrolment).changeType(DependantChangeType.ADD)
                .fullName(input.fullName().trim()).relationship(input.relationship()).dateOfBirth(input.dateOfBirth())
                .build());
        tellApprovers(displayName(user) + " asked to add a dependant to their health insurance");
        return toResponse(r);
    }

    @Transactional
    public DependantChangeResponse requestRemoveDependant(User user, Long dependantId) {
        StaffProfile me = myProfile(user);
        HealthInsuranceEnrolment enrolment = myEnrolment(me);
        InsuranceDependant d = enrolment.getDependants().stream().filter(x -> x.getId().equals(dependantId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Dependant not found on your health insurance"));
        boolean alreadyAsked = dependantRequests.findByStaffProfileOrderByCreatedAtDesc(me).stream()
                .anyMatch(r -> r.getStatus() == DependantChangeStatus.PENDING && dependantId.equals(r.getDependantId()));
        if (alreadyAsked) throw new IllegalArgumentException("You have already asked to remove this dependant");
        DependantChangeRequest r = dependantRequests.save(DependantChangeRequest.builder()
                .staffProfile(me).enrolment(enrolment).changeType(DependantChangeType.REMOVE).dependantId(d.getId())
                .fullName(d.getFullName()).relationship(d.getRelationship()).dateOfBirth(d.getDateOfBirth())
                .build());
        tellApprovers(displayName(user) + " asked to remove a dependant from their health insurance");
        return toResponse(r);
    }

    @Transactional
    public DependantChangeResponse cancelDependantRequest(User user, Long requestId) {
        DependantChangeRequest r = findDependantRequest(requestId);
        if (!r.getStaffProfile().getId().equals(myProfile(user).getId())) throw new AccessDeniedException("This request is not yours");
        if (r.getStatus() != DependantChangeStatus.PENDING) throw new IllegalArgumentException("This request has already been dealt with");
        r.setStatus(DependantChangeStatus.CANCELLED);
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(displayName(user));
        return toResponse(r);
    }

    // ---- medical staff and HR ----

    @Transactional(readOnly = true)
    public List<StaffOption> staffOptions() {
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), staffName(s), s.getStaffNumber(), unitName(s)))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Someone's medical file, cut down to what {@code access} allows, and recorded in the audit log. */
    @Transactional(readOnly = true)
    public MedicalFile staffFile(Long staffId, User viewer, MedicalAccess access, String ipAddress) {
        requireAccess(access);
        StaffProfile staff = findStaff(staffId);
        boolean owner = staff.getUser() != null && staff.getUser().getId() != null
                && staff.getUser().getId().equals(viewer.getId());
        if (!owner) {
            audit.record(viewer.getUsername(), "READ", "/api/medical/staff/" + staffId + " (" + access.name().toLowerCase(Locale.ROOT) + " view)",
                    200, ipAddress);
        }
        return file(staff, owner || access == MedicalAccess.CLINICAL);
    }

    /** Latest fitness checks whose next one is overdue or due within {@link #DUE_SOON_DAYS} days. No clinical detail. */
    @Transactional(readOnly = true)
    public List<DueCheck> dueChecks(MedicalAccess access) {
        requireAccess(access);
        LocalDate today = today();
        return checks.findBySupersededFalseAndNextDueDateLessThanEqualOrderByNextDueDateAsc(today.plusDays(DUE_SOON_DAYS)).stream()
                .filter(c -> c.getStaffProfile().getEmploymentStatus() != EmploymentStatus.SEPARATED)
                .map(c -> new DueCheck(c.getId(), c.getStaffProfile().getId(), staffName(c.getStaffProfile()),
                        c.getStaffProfile().getStaffNumber(), c.getCheckType(), c.getOutcome(), c.getNextDueDate(),
                        c.getNextDueDate().isBefore(today)))
                .toList();
    }

    @Transactional
    public FitnessCheckResponse recordFitnessCheck(RecordFitnessCheck req, User user) {
        StaffProfile staff = findStaff(req.staffProfileId());
        LocalDate today = today();
        if (req.checkDate().isAfter(today)) throw new IllegalArgumentException("The check date cannot be in the future");
        String restrictions = blankToNull(req.restrictions());
        LocalDate reviewDate = req.reviewDate();
        LocalDate nextDue = req.nextDueDate();
        switch (req.outcome()) {
            case FIT_WITH_RESTRICTIONS -> {
                if (restrictions == null) throw new IllegalArgumentException("Describe the restrictions");
                reviewDate = null;
            }
            case REVIEW -> {
                if (reviewDate == null) throw new IllegalArgumentException("Give the date of the review");
                if (!reviewDate.isAfter(req.checkDate())) throw new IllegalArgumentException("The review must be after the check");
                restrictions = null;
                if (nextDue == null) nextDue = reviewDate;
            }
            default -> {
                restrictions = null;
                reviewDate = null;
            }
        }
        if (nextDue != null && !nextDue.isAfter(req.checkDate())) {
            throw new IllegalArgumentException("The next check must be due after this one");
        }
        // Only the latest check per person counts towards what is due; a back-dated entry is recorded as history.
        List<FitnessCheck> current = checks.findByStaffProfileAndSupersededFalse(staff);
        boolean newer = current.stream().noneMatch(c -> c.getCheckDate().isAfter(req.checkDate()));
        if (newer) current.forEach(c -> c.setSuperseded(true));
        FitnessCheck saved = checks.save(FitnessCheck.builder()
                .staffProfile(staff).checkType(req.checkType()).checkDate(req.checkDate())
                .examiner(req.examiner().trim()).outcome(req.outcome()).restrictions(restrictions)
                .reviewDate(reviewDate).nextDueDate(nextDue).clinicalNotes(blankToNull(req.clinicalNotes()))
                .superseded(!newer)
                .build());
        tellOwner(staff, "A fitness-for-duty result was added to your health record");
        return toResponse(saved, true);
    }

    @Transactional
    public SickNoteResponse recordSickNote(RecordSickNote req, User user) {
        StaffProfile staff = findStaff(req.staffProfileId());
        if (req.endDate().isBefore(req.startDate())) throw new IllegalArgumentException("The last day off must not be before the first");
        int days = Math.toIntExact(ChronoUnit.DAYS.between(req.startDate(), req.endDate()) + 1);
        if (days > 366) throw new IllegalArgumentException("A sick note can cover at most a year");
        SickNote note = sickNotes.save(SickNote.builder()
                .staffProfile(staff).startDate(req.startDate()).endDate(req.endDate()).numberOfDays(days)
                .issuingDoctor(req.issuingDoctor().trim()).reason(req.reason().trim())
                .build());
        if (req.recordAsLeave()) addLeave(note, user);
        tellOwner(staff, "A sick note from the staff clinic was added to your health record");
        return toResponse(note, true);
    }

    @Transactional
    public SickNoteResponse recordSickNoteAsLeave(Long id, User user) {
        SickNote note = sickNotes.findById(id).orElseThrow(() -> new NoSuchElementException("Sick note not found"));
        if (note.getLeaveRequest() != null) throw new IllegalArgumentException("This sick note is already recorded as leave");
        addLeave(note, user);
        return toResponse(note, true);
    }

    private void addLeave(SickNote note, User user) {
        // The leave module only ever gets the dates and a neutral reason, never the diagnosis.
        note.setLeaveRequest(leave.recordCertifiedSickLeave(note.getStaffProfile(), note.getStartDate(), note.getEndDate(), user));
    }

    @Transactional
    public EnrolmentResponse saveEnrolment(Long staffId, SaveEnrolment req, MedicalAccess access) {
        requireAccess(access);
        StaffProfile staff = findStaff(staffId);
        if (req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new IllegalArgumentException("The end date must not be before the start date");
        }
        if (req.scheme() == InsuranceScheme.HMO && blankToNull(req.hmoName()) == null) {
            throw new IllegalArgumentException("Give the name of the HMO");
        }
        HealthInsuranceEnrolment e = enrolments.findByStaffProfile(staff)
                .orElseGet(() -> HealthInsuranceEnrolment.builder().staffProfile(staff).build());
        e.setScheme(req.scheme());
        e.setHmoName(blankToNull(req.hmoName()));
        e.setMembershipNumber(req.membershipNumber().trim());
        e.setPlan(blankToNull(req.plan()));
        e.setStartDate(req.startDate());
        e.setEndDate(req.endDate());
        e.setUpdatedAt(clock.instant());
        if (req.dependants() != null) {
            req.dependants().forEach(d -> checkBirthDate(d.dateOfBirth()));
            if (e.getHealthScheme() != null) {
                e.getHealthScheme().checkDependants(req.dependants().stream()
                        .map(d -> new HealthScheme.Person(d.relationship(), d.dateOfBirth())).toList(), today());
            }
            // Keep card numbers already recorded for people who stay on the enrolment.
            Map<String, String> cards = new HashMap<>();
            e.getDependants().forEach(d -> { if (d.getCardNumber() != null) cards.put(d.getFullName().toLowerCase(Locale.ROOT), d.getCardNumber()); });
            e.getDependants().clear();
            for (DependantInput d : req.dependants()) {
                InsuranceDependant added = dependant(e, d);
                added.setCardNumber(cards.get(added.getFullName().toLowerCase(Locale.ROOT)));
                e.getDependants().add(added);
            }
        }
        return toResponse(enrolments.save(e));
    }

    @Transactional(readOnly = true)
    public List<DependantChangeResponse> pendingDependantRequests(MedicalAccess access) {
        requireAccess(access);
        return dependantRequests.findByStatusOrderByCreatedAtAsc(DependantChangeStatus.PENDING).stream()
                .map(MedicalService::toResponse).toList();
    }

    @Transactional
    public DependantChangeResponse decideDependantRequest(Long id, boolean approve, String comment, User user, MedicalAccess access) {
        requireAccess(access);
        DependantChangeRequest r = findDependantRequest(id);
        if (r.getStatus() != DependantChangeStatus.PENDING) throw new IllegalArgumentException("This request has already been dealt with");
        String note = blankToNull(comment);
        if (!approve && note == null) throw new IllegalArgumentException("Say why the request is declined");
        if (approve) {
            HealthInsuranceEnrolment e = r.getEnrolment();
            if (r.getChangeType() == DependantChangeType.ADD) {
                DependantInput added = new DependantInput(r.getFullName(), r.getRelationship(), r.getDateOfBirth());
                checkDependantLimit(e, added, false);
                e.getDependants().add(dependant(e, added));
            } else {
                e.getDependants().removeIf(d -> d.getId().equals(r.getDependantId()));
            }
            enrolments.save(e);
        }
        r.setStatus(approve ? DependantChangeStatus.APPROVED : DependantChangeStatus.DECLINED);
        r.setDecisionComment(note);
        r.setDecidedAt(clock.instant());
        r.setDecidedBy(displayName(user));
        tellOwner(r.getStaffProfile(), "Your request to " + (r.getChangeType() == DependantChangeType.ADD ? "add" : "remove")
                + " a dependant on your health insurance was " + (approve ? "approved" : "declined"));
        return toResponse(r);
    }

    // ---- dashboard counts ----

    public long countOverdueChecks() { return checks.countBySupersededFalseAndNextDueDateBefore(today()); }

    /** Due within {@link #DUE_SOON_DAYS} days but not yet overdue. */
    public long countChecksDueSoon() {
        return checks.countBySupersededFalseAndNextDueDateLessThanEqual(today().plusDays(DUE_SOON_DAYS)) - countOverdueChecks();
    }

    public long countDependantRequests() { return dependantRequests.countByStatus(DependantChangeStatus.PENDING); }

    // ---- shaping: the only place confidential fields are let through ----

    private MedicalFile file(StaffProfile s, boolean clinical) {
        return new MedicalFile(s.getId(), staffName(s), s.getStaffNumber(), unitName(s), clinical,
                checks.findByStaffProfileOrderByCheckDateDescIdDesc(s).stream().map(c -> toResponse(c, clinical)).toList(),
                sickNotes.findByStaffProfileOrderByStartDateDescIdDesc(s).stream().map(n -> toResponse(n, clinical)).toList(),
                enrolments.findByStaffProfile(s).map(MedicalService::toResponse).orElse(null),
                dependantRequests.findByStaffProfileOrderByCreatedAtDesc(s).stream().map(MedicalService::toResponse).toList());
    }

    static FitnessCheckResponse toResponse(FitnessCheck c, boolean clinical) {
        return new FitnessCheckResponse(c.getId(), c.getStaffProfile().getId(), c.getCheckType(), c.getCheckDate(),
                c.getExaminer(), c.getOutcome(), c.getRestrictions(), c.getReviewDate(), c.getNextDueDate(),
                !c.isSuperseded(), clinical ? c.getClinicalNotes() : null);
    }

    static SickNoteResponse toResponse(SickNote n, boolean clinical) {
        return new SickNoteResponse(n.getId(), n.getStaffProfile().getId(), n.getStartDate(), n.getEndDate(),
                n.getNumberOfDays(), SICK_LEAVE_LABEL, n.getLeaveRequest() != null,
                clinical ? n.getIssuingDoctor() : null, clinical ? n.getReason() : null);
    }

    static EnrolmentResponse toResponse(HealthInsuranceEnrolment e) {
        HealthScheme scheme = e.getHealthScheme();
        return new EnrolmentResponse(e.getId(), e.getScheme(), e.getHmoName(), e.getMembershipNumber(), e.getPlan(),
                e.getStartDate(), e.getEndDate(), e.getDependants().stream()
                .map(d -> new DependantResponse(d.getId(), d.getFullName(), d.getRelationship(), d.getDateOfBirth(), d.getCardNumber())).toList(),
                scheme == null ? null : scheme.getId(), scheme == null ? null : scheme.getName(),
                e.getPrimaryProvider() == null ? null : e.getPrimaryProvider().getName());
    }

    /** Applies the scheme's dependant limit, counting the dependants already covered plus those already asked for. */
    private void checkDependantLimit(HealthInsuranceEnrolment e, DependantInput extra, boolean countPending) {
        HealthScheme scheme = e.getHealthScheme();
        if (scheme == null) return;
        List<HealthScheme.Person> people = new ArrayList<>();
        e.getDependants().forEach(d -> people.add(new HealthScheme.Person(d.getRelationship(), d.getDateOfBirth())));
        if (countPending) {
            dependantRequests.findByStaffProfileOrderByCreatedAtDesc(e.getStaffProfile()).stream()
                    .filter(r -> r.getStatus() == DependantChangeStatus.PENDING && r.getChangeType() == DependantChangeType.ADD)
                    .forEach(r -> people.add(new HealthScheme.Person(r.getRelationship(), r.getDateOfBirth())));
        }
        people.add(new HealthScheme.Person(extra.relationship(), extra.dateOfBirth()));
        scheme.checkDependants(people, today());
    }

    static DependantChangeResponse toResponse(DependantChangeRequest r) {
        StaffProfile s = r.getStaffProfile();
        return new DependantChangeResponse(r.getId(), s.getId(), staffName(s), s.getStaffNumber(), r.getChangeType(),
                r.getDependantId(), r.getFullName(), r.getRelationship(), r.getDateOfBirth(), r.getStatus(),
                r.getDecisionComment(), r.getCreatedAt(), r.getDecidedAt());
    }

    // ---- helpers ----

    private static void requireAccess(MedicalAccess access) {
        if (access == null || access == MedicalAccess.NONE) throw new AccessDeniedException("You cannot see medical records");
    }

    private void checkBirthDate(LocalDate dob) {
        if (dob != null && dob.isAfter(today())) throw new IllegalArgumentException("A date of birth cannot be in the future");
    }

    private static InsuranceDependant dependant(HealthInsuranceEnrolment e, DependantInput d) {
        return InsuranceDependant.builder().enrolment(e).fullName(d.fullName().trim())
                .relationship(d.relationship()).dateOfBirth(d.dateOfBirth()).build();
    }

    private void tellApprovers(String message) {
        Set<Long> told = new HashSet<>();
        for (String role : List.of(MEDICAL_ROLE, HR_ROLE)) {
            for (User u : users.findByRoles_NameAndEnabledTrue(role)) {
                if (told.add(u.getId())) notifications.notify(u, message, "/medical");
            }
        }
    }

    /** Notifications can be emailed, so they never carry clinical detail. */
    private void tellOwner(StaffProfile staff, String message) {
        if (staff.getUser() != null) notifications.notify(staff.getUser(), message, "/my-health");
    }

    private HealthInsuranceEnrolment myEnrolment(StaffProfile me) {
        return enrolments.findByStaffProfile(me)
                .orElseThrow(() -> new IllegalArgumentException("You are not enrolled on a health insurance scheme yet"));
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    private static String unitName(StaffProfile s) { return s.getOrgUnit() == null ? null : s.getOrgUnit().getName(); }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private StaffProfile findStaff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
    }

    private DependantChangeRequest findDependantRequest(Long id) {
        return dependantRequests.findById(id).orElseThrow(() -> new NoSuchElementException("Request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }
}
