package com.uniservice.separation.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.auth.service.RefreshTokenService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.housing.repository.HousingAllocationRepository;
import com.uniservice.property.repository.PropertyAssignmentRepository;
import com.uniservice.property.service.PropertyService;
import com.uniservice.separation.dto.SeparationDtos.*;
import com.uniservice.separation.entity.*;
import com.uniservice.separation.repository.ExitClearanceTaskRepository;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SeparationService {

    /** Department, task. Generated when a separation is approved. */
    static final List<String[]> DEFAULT_CLEARANCE = List.of(
            new String[]{"Line manager", "Handover of duties and work in progress"},
            new String[]{"Facilities", SeparationService.PROPERTY_TASK},
            new String[]{"Estates", SeparationService.HOUSING_TASK},
            new String[]{"Security", "Return of staff ID card and keys"},
            new String[]{"Library", "Library clearance (no outstanding loans)"},
            new String[]{"Finance", "Finance clearance (loans, advances, imprests)"},
            new String[]{"ICT", "Revoke system access and archive institutional email"},
            new String[]{"HR", "Exit interview"});

    /** The clearance item that lists, and waits for, university property the leaver still holds. */
    static final String PROPERTY_TASK = "Return of university property and equipment";

    /** The clearance item that waits until the leaver has vacated any university quarters they occupy. */
    static final String HOUSING_TASK = "Return of university quarters";

    /** Added to the clearance of a leaver who still owes return of service under a study fellowship bond. */
    static final String BOND_TASK = "Owes bond: study fellowship return of service not yet served";

    private static final List<SeparationStatus> OPEN = List.of(SeparationStatus.SUBMITTED, SeparationStatus.APPROVED);

    private final SeparationRequestRepository requests;
    private final ExitClearanceTaskRepository tasks;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final RefreshTokenService refreshTokens;
    private final NotificationService notifications;
    private final Clock clock;
    private final PropertyAssignmentRepository propertyAssignments;
    private final HousingAllocationRepository housingAllocations;
    private final com.uniservice.sabbatical.service.SabbaticalService sabbatical;
    private final ApplicationEventPublisher events;

    // ---- staff self service ----

    @Transactional
    public SeparationResponse submitMine(SubmitSeparationRequest request, User user) {
        if (!request.separationType().isSelfService()) {
            throw new IllegalArgumentException("Only resignation or retirement can be submitted by staff");
        }
        StaffProfile profile = staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
        SeparationRequest saved = create(profile, request, false, user);
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, staffName(profile) + " submitted a " + label(request.separationType())
                    + " (last working day " + request.lastWorkingDay() + ")", "/offboarding");
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<SeparationResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> requests.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional
    public SeparationResponse withdraw(Long id, User user) {
        SeparationRequest r = find(id);
        if (!r.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your request");
        }
        if (r.getStatus() != SeparationStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only a request that has not been reviewed can be withdrawn");
        }
        r.setStatus(SeparationStatus.WITHDRAWN);
        return save(r, user);
    }

    @Transactional(readOnly = true)
    public List<ClearanceTaskResponse> myClearance(Long id, User user) {
        SeparationRequest r = find(id);
        if (!r.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your request");
        }
        return tasks.findBySeparationRequestOrderByIdAsc(r).stream().map(this::toResponse).toList();
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<SeparationResponse> list(SeparationStatus status) {
        return (status == null ? requests.findAllByOrderByCreatedAtDesc() : requests.findByStatusOrderByCreatedAtDesc(status))
                .stream().map(this::toResponse).toList();
    }

    /** HR records a separation on a staff member's behalf (any type); it is approved immediately. */
    @Transactional
    public SeparationResponse initiate(Long staffProfileId, SubmitSeparationRequest request, User actor) {
        StaffProfile profile = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        SeparationRequest r = create(profile, request, true, actor);
        approveInternal(r, "Initiated by HR", actor);
        notifications.notify(profile.getUser(), "HR has recorded your " + label(request.separationType())
                + " with last working day " + request.lastWorkingDay() + ". Your exit clearance has started.", "/my-exit");
        return toResponse(r);
    }

    @Transactional
    public SeparationResponse approve(Long id, ReviewRequest review, User actor) {
        SeparationRequest r = find(id);
        if (r.getStatus() != SeparationStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only a submitted request can be approved");
        }
        approveInternal(r, review.comment(), actor);
        notifications.notify(r.getStaffProfile().getUser(),
                "Your " + label(r.getSeparationType()) + " has been approved. Please complete your exit clearance.", "/my-exit");
        return toResponse(r);
    }

    @Transactional
    public SeparationResponse reject(Long id, ReviewRequest review, User actor) {
        SeparationRequest r = find(id);
        if (r.getStatus() != SeparationStatus.SUBMITTED) {
            throw new IllegalArgumentException("Only a submitted request can be rejected");
        }
        r.setStatus(SeparationStatus.REJECTED);
        r.setReviewedBy(actor.getUsername());
        r.setReviewedAt(clock.instant());
        r.setReviewComment(review.comment());
        SeparationResponse response = save(r, actor);
        notifications.notify(r.getStaffProfile().getUser(),
                "Your " + label(r.getSeparationType()) + " was not approved" + (review.comment() == null || review.comment().isBlank() ? "." : ": " + review.comment()), "/my-exit");
        return response;
    }

    @Transactional(readOnly = true)
    public List<ClearanceTaskResponse> clearance(Long id) {
        return tasks.findBySeparationRequestOrderByIdAsc(find(id)).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ClearanceTaskResponse clear(Long taskId, ClearanceUpdateRequest update, User actor) {
        ExitClearanceTask t = findTask(taskId);
        List<String> quarters = quartersHeld(t);
        if (!quarters.isEmpty()) {
            throw new IllegalArgumentException("This staff member still occupies " + String.join(", ", quarters)
                    + ". Record their vacating under Housing first.");
        }
        List<String> held = propertyHeld(t);
        if (!held.isEmpty()) {
            throw new IllegalArgumentException(held.size() + " item(s) of university property are still with this staff member: "
                    + String.join(", ", held) + ". Record their return first.");
        }
        t.setStatus(ClearanceStatus.CLEARED);
        t.setNotes(update.notes());
        t.setCompletedBy(actor.getUsername());
        t.setCompletedAt(clock.instant());
        t.setUpdatedBy(actor.getUsername());
        t.setUpdatedAt(Instant.now());
        return toResponse(tasks.save(t));
    }

    @Transactional
    public ClearanceTaskResponse reopen(Long taskId, User actor) {
        ExitClearanceTask t = findTask(taskId);
        t.setStatus(ClearanceStatus.PENDING);
        t.setCompletedBy(null);
        t.setCompletedAt(null);
        t.setUpdatedBy(actor.getUsername());
        t.setUpdatedAt(Instant.now());
        return toResponse(tasks.save(t));
    }

    /**
     * Closes the exit once every clearance item is cleared: records the final settlement, marks the staff profile
     * SEPARATED (which removes them from payroll and attendance) and, by default, disables their login.
     */
    @Transactional
    public SeparationResponse complete(Long id, CompleteSeparationRequest request, User actor) {
        SeparationRequest r = find(id);
        if (r.getStatus() != SeparationStatus.APPROVED) {
            throw new IllegalArgumentException("Only an approved separation can be completed");
        }
        long pending = tasks.countBySeparationRequestAndStatus(r, ClearanceStatus.PENDING);
        if (pending > 0) {
            throw new IllegalArgumentException(pending + " clearance item(s) are still pending");
        }
        r.setStatus(SeparationStatus.COMPLETED);
        r.setSettlementAmount(request.settlementAmount());
        r.setSettlementNotes(request.settlementNotes());
        r.setExitInterviewNotes(request.exitInterviewNotes());
        r.setCompletedBy(actor.getUsername());
        r.setCompletedAt(clock.instant());

        StaffProfile profile = r.getStaffProfile();
        profile.setEmploymentStatus(EmploymentStatus.SEPARATED);
        profile.setUpdatedBy(actor.getUsername());
        profile.setUpdatedAt(Instant.now());
        staffProfiles.save(profile);

        User user = profile.getUser();
        if (request.disableAccount()) {
            user.setEnabled(false);
            users.save(user);
            refreshTokens.revokeAll(user);
        } else {
            notifications.notify(user, "Your exit from the university has been completed. Thank you for your service.", "/my-exit");
        }
        return save(r, actor);
    }

    // ---- helpers ----

    private SeparationRequest create(StaffProfile profile, SubmitSeparationRequest request, boolean byHr, User actor) {
        if (profile.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This staff member has already separated");
        }
        if (requests.existsByStaffProfileAndStatusIn(profile, OPEN)) {
            throw new IllegalArgumentException("There is already an open exit request for this staff member");
        }
        if (!byHr && request.lastWorkingDay().isBefore(LocalDate.now(clock))) {
            throw new IllegalArgumentException("The last working day cannot be in the past");
        }
        SeparationRequest r = SeparationRequest.builder().staffProfile(profile).separationType(request.separationType())
                .reason(request.reason()).lastWorkingDay(request.lastWorkingDay()).initiatedByHr(byHr).build();
        r.setCreatedBy(actor.getUsername());
        r.setUpdatedBy(actor.getUsername());
        return requests.save(r);
    }

    private void approveInternal(SeparationRequest r, String comment, User actor) {
        r.setStatus(SeparationStatus.APPROVED);
        r.setReviewedBy(actor.getUsername());
        r.setReviewedAt(clock.instant());
        r.setReviewComment(comment);
        save(r, actor);
        for (String[] item : DEFAULT_CLEARANCE) {
            ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).department(item[0]).title(item[1]).build();
            t.setCreatedBy(actor.getUsername());
            t.setUpdatedBy(actor.getUsername());
            tasks.save(t);
        }
        // A leaver who has not yet served a study fellowship bond is flagged as owing bond.
        sabbatical.bondOwedNote(r.getStaffProfile()).ifPresent(note -> {
            ExitClearanceTask t = ExitClearanceTask.builder().separationRequest(r).department("HR").title(BOND_TASK).notes(note).build();
            t.setCreatedBy(actor.getUsername());
            t.setUpdatedBy(actor.getUsername());
            tasks.save(t);
        });
        events.publishEvent(new SeparationApprovedEvent(r.getId(), r.getSeparationType()));
    }

    private SeparationResponse save(SeparationRequest r, User actor) {
        r.setUpdatedBy(actor.getUsername());
        r.setUpdatedAt(Instant.now());
        return toResponse(requests.save(r));
    }

    private SeparationRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> new IllegalArgumentException("Exit request not found"));
    }

    private ExitClearanceTask findTask(Long id) {
        ExitClearanceTask t = tasks.findById(id).orElseThrow(() -> new IllegalArgumentException("Clearance item not found"));
        if (t.getSeparationRequest().getStatus() != SeparationStatus.APPROVED) {
            throw new IllegalArgumentException("Clearance can only change while the exit is in progress");
        }
        return t;
    }

    private static String staffName(StaffProfile p) {
        return p.getUser().getFirstName() + " " + p.getUser().getLastName();
    }

    private static String label(SeparationType type) {
        return type.name().toLowerCase().replace('_', ' ');
    }

    private SeparationResponse toResponse(SeparationRequest r) {
        StaffProfile p = r.getStaffProfile();
        List<ExitClearanceTask> items = r.getId() == null ? List.of() : tasks.findBySeparationRequestOrderByIdAsc(r);
        int done = (int) items.stream().filter(t -> t.getStatus() == ClearanceStatus.CLEARED).count();
        return new SeparationResponse(r.getId(), p.getId(), staffName(p), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), r.getSeparationType(), r.getStatus(),
                r.getReason(), r.getLastWorkingDay(), r.isInitiatedByHr(), r.getCreatedAt(), r.getReviewedBy(),
                r.getReviewedAt(), r.getReviewComment(), r.getExitInterviewNotes(), r.getSettlementAmount(),
                r.getSettlementNotes(), r.getCompletedBy(), r.getCompletedAt(), items.size(), done);
    }

    private ClearanceTaskResponse toResponse(ExitClearanceTask t) {
        return new ClearanceTaskResponse(t.getId(), t.getSeparationRequest().getId(), t.getTitle(), t.getDepartment(),
                t.getStatus(), t.getNotes(), t.getCompletedBy(), t.getCompletedAt(), outstanding(t));
    }

    /** Items the leaver still holds, for the property clearance item only; empty for every other item. */
    private List<String> propertyHeld(ExitClearanceTask t) {
        if (!PROPERTY_TASK.equals(t.getTitle())) return List.of();
        return propertyAssignments.findByStaffProfileAndReturnedOnIsNullOrderByIssuedOnAscIdAsc(t.getSeparationRequest().getStaffProfile())
                .stream().map(a -> PropertyService.describe(a.getItem())).toList();
    }

    /** What the leaver still holds for this clearance item: property items, or the quarters they occupy. */
    private List<String> outstanding(ExitClearanceTask t) {
        return HOUSING_TASK.equals(t.getTitle()) ? quartersHeld(t) : propertyHeld(t);
    }

    /** The university quarters the leaver still occupies, for the housing clearance item only; empty otherwise. */
    private List<String> quartersHeld(ExitClearanceTask t) {
        if (!HOUSING_TASK.equals(t.getTitle())) return List.of();
        return housingAllocations.findFirstByStaffProfileAndVacatedOnIsNull(t.getSeparationRequest().getStaffProfile())
                .map(a -> List.of(a.getUnit().address() + " (occupied since " + a.getOccupiedOn() + ")"))
                .orElse(List.of());
    }
}
