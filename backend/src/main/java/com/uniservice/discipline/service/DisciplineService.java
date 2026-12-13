package com.uniservice.discipline.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.discipline.dto.DisciplineDtos.*;
import com.uniservice.discipline.entity.*;
import com.uniservice.discipline.repository.DisciplinaryCaseRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.separation.dto.SeparationDtos.SubmitSeparationRequest;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.service.SeparationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/**
 * Disciplinary cases: HR issues a query, the staff member replies in writing, a panel may hear the case, HR records the
 * outcome, the staff member may appeal within {@link #APPEAL_DAYS} days, and HR closes the case. A suspension marks the
 * staff profile SUSPENDED until it is lifted or overturned; a dismissal that stands starts a termination exit when the
 * case is closed.
 */
@Service
@RequiredArgsConstructor
public class DisciplineService {

    public static final int APPEAL_DAYS = 14;
    private static final Set<CaseStatus> OPEN = Set.of(CaseStatus.QUERY_ISSUED, CaseStatus.RESPONDED, CaseStatus.HEARING_SCHEDULED);

    private final DisciplinaryCaseRepository cases;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final SeparationService separations;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public List<CaseResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> cases.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(c -> toResponse(c, false)).toList())
                .orElse(List.of());
    }

    @Transactional
    public CaseResponse respond(Long id, StatementRequest request, User user) {
        DisciplinaryCase c = findOwn(id, user);
        if (c.getStatus() != CaseStatus.QUERY_ISSUED) {
            throw new IllegalArgumentException("This query has already been answered or has moved on");
        }
        c.setStaffResponse(request.text());
        c.setRespondedAt(clock.instant());
        c.setStatus(CaseStatus.RESPONDED);
        notifyHr(staffName(c.getStaffProfile()) + " replied to disciplinary query #" + c.getId());
        return save(c, user, false);
    }

    @Transactional
    public CaseResponse appeal(Long id, StatementRequest request, User user) {
        DisciplinaryCase c = findOwn(id, user);
        if (!canAppeal(c)) {
            throw new IllegalArgumentException("This decision can no longer be appealed");
        }
        c.setAppealText(request.text());
        c.setAppealedAt(clock.instant());
        c.setStatus(CaseStatus.APPEALED);
        notifyHr(staffName(c.getStaffProfile()) + " appealed the decision on disciplinary case #" + c.getId());
        return save(c, user, false);
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<CaseResponse> list(CaseStatus status) {
        return (status == null ? cases.findAllByOrderByCreatedAtDesc() : cases.findByStatusOrderByCreatedAtDesc(status))
                .stream().map(c -> toResponse(c, true)).toList();
    }

    @Transactional(readOnly = true)
    public List<CaseResponse> forStaff(Long staffProfileId) {
        return cases.findByStaffProfileOrderByCreatedAtDesc(findStaff(staffProfileId)).stream().map(c -> toResponse(c, true)).toList();
    }

    @Transactional
    public CaseResponse open(Long staffProfileId, OpenCaseRequest request, User actor) {
        StaffProfile profile = findStaff(staffProfileId);
        if (profile.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This staff member has separated from the university");
        }
        if (request.incidentDate().isAfter(today())) {
            throw new IllegalArgumentException("The incident date cannot be in the future");
        }
        if (!request.responseDueDate().isAfter(today())) {
            throw new IllegalArgumentException("The response due date must be in the future");
        }
        DisciplinaryCase c = DisciplinaryCase.builder().staffProfile(profile).category(request.category())
                .allegation(request.allegation()).incidentDate(request.incidentDate()).responseDueDate(request.responseDueDate()).build();
        c.setCreatedBy(actor.getUsername());
        CaseResponse saved = save(c, actor, true);
        notifications.notify(profile.getUser(), "You have been issued a disciplinary query. Please reply in writing by "
                + request.responseDueDate() + ".", "/my-cases");
        return saved;
    }

    /** Sets (or moves) the panel hearing, once the staff member has replied or the reply deadline has passed. */
    @Transactional
    public CaseResponse scheduleHearing(Long id, HearingRequest request, User actor) {
        DisciplinaryCase c = find(id);
        requireReadyForReview(c);
        if (request.hearingDate().isBefore(today())) {
            throw new IllegalArgumentException("The hearing date cannot be in the past");
        }
        c.setHearingDate(request.hearingDate());
        c.setPanel(request.panel());
        c.setStatus(CaseStatus.HEARING_SCHEDULED);
        notifications.notify(c.getStaffProfile().getUser(), "A disciplinary panel will hear your case on " + request.hearingDate()
                + ". Panel: " + request.panel(), "/my-cases");
        return save(c, actor, true);
    }

    @Transactional
    public CaseResponse decide(Long id, DecisionRequest request, User actor) {
        DisciplinaryCase c = find(id);
        requireReadyForReview(c);
        if (request.outcome() == CaseOutcome.SUSPENSION) {
            if (request.suspensionStart() == null || request.suspensionEnd() == null) {
                throw new IllegalArgumentException("A suspension needs a start and an end date");
            }
            if (request.suspensionEnd().isBefore(request.suspensionStart())) {
                throw new IllegalArgumentException("The suspension cannot end before it starts");
            }
            c.setSuspensionStart(request.suspensionStart());
            c.setSuspensionEnd(request.suspensionEnd());
            setEmploymentStatus(c.getStaffProfile(), EmploymentStatus.SUSPENDED, actor);
        }
        c.setOutcome(request.outcome());
        c.setOutcomeNotes(request.outcomeNotes());
        c.setHearingNotes(request.hearingNotes());
        c.setDecidedBy(actor.getUsername());
        c.setDecidedAt(clock.instant());
        if (request.outcome() == CaseOutcome.NO_CASE) {
            c.setStatus(CaseStatus.CLOSED);
            c.setClosedBy(actor.getUsername());
            c.setClosedAt(clock.instant());
            notifications.notify(c.getStaffProfile().getUser(), "Disciplinary case #" + c.getId() + " has been closed with no case to answer.", "/my-cases");
        } else {
            c.setStatus(CaseStatus.DECIDED);
            notifications.notify(c.getStaffProfile().getUser(), "A decision has been made on disciplinary case #" + c.getId() + ": "
                    + label(request.outcome()) + ". You may appeal within " + APPEAL_DAYS + " days.", "/my-cases");
        }
        return save(c, actor, true);
    }

    @Transactional
    public CaseResponse decideAppeal(Long id, AppealDecisionRequest request, User actor) {
        DisciplinaryCase c = find(id);
        if (c.getStatus() != CaseStatus.APPEALED) {
            throw new IllegalArgumentException("There is no pending appeal on this case");
        }
        c.setAppealOutcome(request.outcome());
        c.setAppealNotes(request.notes());
        c.setAppealDecidedBy(actor.getUsername());
        c.setAppealDecidedAt(clock.instant());
        c.setStatus(CaseStatus.DECIDED);
        if (request.outcome() == AppealOutcome.OVERTURNED && c.getOutcome() == CaseOutcome.SUSPENSION
                && c.getStaffProfile().getEmploymentStatus() == EmploymentStatus.SUSPENDED) {
            setEmploymentStatus(c.getStaffProfile(), EmploymentStatus.ACTIVE, actor);
        }
        notifications.notify(c.getStaffProfile().getUser(), "Your appeal on disciplinary case #" + c.getId() + " was "
                + (request.outcome() == AppealOutcome.OVERTURNED ? "successful; the decision has been overturned." : "not successful; the decision stands."), "/my-cases");
        return save(c, actor, true);
    }

    /** Ends a suspension early or on its end date, returning the staff member to ACTIVE. */
    @Transactional
    public CaseResponse liftSuspension(Long id, User actor) {
        DisciplinaryCase c = find(id);
        if (c.getOutcome() != CaseOutcome.SUSPENSION || c.getStaffProfile().getEmploymentStatus() != EmploymentStatus.SUSPENDED) {
            throw new IllegalArgumentException("There is no suspension in force to lift");
        }
        setEmploymentStatus(c.getStaffProfile(), EmploymentStatus.ACTIVE, actor);
        notifications.notify(c.getStaffProfile().getUser(), "Your suspension has been lifted. Welcome back.", "/my-cases");
        return save(c, actor, true);
    }

    /**
     * Closes a decided case once any appeal is settled or the appeal window has passed. A dismissal that was not
     * overturned starts a termination exit in offboarding, with today as the last working day.
     */
    @Transactional
    public CaseResponse close(Long id, User actor) {
        DisciplinaryCase c = find(id);
        if (c.getStatus() != CaseStatus.DECIDED) {
            throw new IllegalArgumentException(c.getStatus() == CaseStatus.APPEALED
                    ? "Decide the appeal before closing the case" : "Only a decided case can be closed");
        }
        if (c.getAppealOutcome() == null && !today().isAfter(appealDeadline(c))) {
            throw new IllegalArgumentException("The appeal window is open until " + appealDeadline(c));
        }
        c.setStatus(CaseStatus.CLOSED);
        c.setClosedBy(actor.getUsername());
        c.setClosedAt(clock.instant());
        CaseResponse response = save(c, actor, true);
        if (c.getOutcome() == CaseOutcome.DISMISSAL && c.getAppealOutcome() != AppealOutcome.OVERTURNED) {
            separations.initiate(c.getStaffProfile().getId(), new SubmitSeparationRequest(SeparationType.TERMINATION,
                    "Dismissed following disciplinary case #" + c.getId(), today()), actor);
        }
        return response;
    }

    @Transactional
    public CaseResponse withdraw(Long id, CommentRequest request, User actor) {
        DisciplinaryCase c = find(id);
        if (!OPEN.contains(c.getStatus())) {
            throw new IllegalArgumentException("Only a case that has not been decided can be withdrawn");
        }
        c.setStatus(CaseStatus.WITHDRAWN);
        c.setOutcomeNotes(request.comment());
        c.setClosedBy(actor.getUsername());
        c.setClosedAt(clock.instant());
        notifications.notify(c.getStaffProfile().getUser(), "Disciplinary query #" + c.getId() + " has been withdrawn.", "/my-cases");
        return save(c, actor, true);
    }

    // ---- helpers ----

    private void requireReadyForReview(DisciplinaryCase c) {
        boolean deadlinePassed = c.getStatus() == CaseStatus.QUERY_ISSUED && c.getResponseDueDate().isBefore(today());
        if (!(c.getStatus() == CaseStatus.RESPONDED || c.getStatus() == CaseStatus.HEARING_SCHEDULED || deadlinePassed)) {
            throw new IllegalArgumentException(c.getStatus() == CaseStatus.QUERY_ISSUED
                    ? "Wait for the staff member's reply or until the reply deadline (" + c.getResponseDueDate() + ") has passed"
                    : "This case has already been decided");
        }
    }

    private LocalDate appealDeadline(DisciplinaryCase c) {
        return c.getDecidedAt() == null ? null : LocalDate.ofInstant(c.getDecidedAt(), clock.getZone()).plusDays(APPEAL_DAYS);
    }

    private boolean canAppeal(DisciplinaryCase c) {
        return c.getStatus() == CaseStatus.DECIDED && c.getAppealOutcome() == null && c.getAppealedAt() == null
                && !today().isAfter(appealDeadline(c));
    }

    private void setEmploymentStatus(StaffProfile profile, EmploymentStatus status, User actor) {
        profile.setEmploymentStatus(status);
        profile.setUpdatedBy(actor.getUsername());
        profile.setUpdatedAt(Instant.now());
        staffProfiles.save(profile);
    }

    private void notifyHr(String message) {
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, message, "/discipline");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private CaseResponse save(DisciplinaryCase c, User actor, boolean internal) {
        c.setUpdatedBy(actor.getUsername());
        c.setUpdatedAt(Instant.now());
        return toResponse(cases.save(c), internal);
    }

    private DisciplinaryCase find(Long id) {
        return cases.findById(id).orElseThrow(() -> new IllegalArgumentException("Disciplinary case not found"));
    }

    private DisciplinaryCase findOwn(Long id, User user) {
        DisciplinaryCase c = find(id);
        if (!c.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your case");
        }
        return c;
    }

    private StaffProfile findStaff(Long id) {
        return staffProfiles.findById(id).orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
    }

    static String staffName(StaffProfile p) {
        return p.getUser().getFirstName() + " " + p.getUser().getLastName();
    }

    private static String label(Enum<?> e) {
        return e.name().toLowerCase().replace('_', ' ');
    }

    /** Internal hearing notes are for HR only and are left out of the staff member's own view. */
    private CaseResponse toResponse(DisciplinaryCase c, boolean internal) {
        StaffProfile p = c.getStaffProfile();
        return new CaseResponse(c.getId(), p.getId(), staffName(p), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), c.getCategory(), c.getStatus(), c.getAllegation(),
                c.getIncidentDate(), c.getResponseDueDate(), c.getStaffResponse(), c.getRespondedAt(), c.getHearingDate(),
                c.getPanel(), internal ? c.getHearingNotes() : null, c.getOutcome(), c.getOutcomeNotes(),
                c.getSuspensionStart(), c.getSuspensionEnd(), c.getDecidedBy(), c.getDecidedAt(), appealDeadline(c),
                canAppeal(c), c.getAppealText(), c.getAppealedAt(), c.getAppealOutcome(), c.getAppealNotes(),
                c.getClosedBy(), c.getClosedAt(), c.getCreatedAt(), c.getCreatedBy());
    }
}
