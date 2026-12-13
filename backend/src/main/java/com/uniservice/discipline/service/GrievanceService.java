package com.uniservice.discipline.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.discipline.dto.DisciplineDtos.*;
import com.uniservice.discipline.entity.Grievance;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.discipline.repository.GrievanceRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Staff grievances: submitted by staff, reviewed by HR, then resolved or dismissed with a written answer. */
@Service
@RequiredArgsConstructor
public class GrievanceService {

    private static final List<GrievanceStatus> OPEN = List.of(GrievanceStatus.SUBMITTED, GrievanceStatus.UNDER_REVIEW);

    private final GrievanceRepository grievances;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    @Transactional
    public GrievanceResponse submit(GrievanceRequest request, User user) {
        StaffProfile profile = staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
        Grievance g = Grievance.builder().staffProfile(profile).category(request.category()).subject(request.subject().trim())
                .description(request.description()).againstParty(request.againstParty()).confidential(request.confidential()).build();
        g.setCreatedBy(user.getUsername());
        GrievanceResponse saved = save(g, user);
        // A confidential grievance does not name the person who raised it in the notification.
        String who = request.confidential() ? "A confidential grievance" : DisciplineService.staffName(profile) + " raised a grievance";
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, who + " was submitted: " + g.getSubject(), "/discipline");
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public List<GrievanceResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> grievances.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional
    public GrievanceResponse withdraw(Long id, User user) {
        Grievance g = find(id);
        if (!g.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your grievance");
        }
        requireOpen(g);
        g.setStatus(GrievanceStatus.WITHDRAWN);
        return save(g, user);
    }

    // ---- HR ----

    @Transactional(readOnly = true)
    public List<GrievanceResponse> list(GrievanceStatus status) {
        return (status == null ? grievances.findAllByOrderByCreatedAtDesc() : grievances.findByStatusOrderByCreatedAtDesc(status))
                .stream().map(this::toResponse).toList();
    }

    /** Acknowledges the grievance and records who is looking into it. */
    @Transactional
    public GrievanceResponse review(Long id, AssignRequest request, User actor) {
        Grievance g = find(id);
        requireOpen(g);
        g.setStatus(GrievanceStatus.UNDER_REVIEW);
        g.setAssignedTo(request.assignedTo() == null || request.assignedTo().isBlank() ? actor.getUsername() : request.assignedTo().trim());
        notifications.notify(g.getStaffProfile().getUser(), "Your grievance \"" + g.getSubject() + "\" is being reviewed.", "/my-cases");
        return save(g, actor);
    }

    @Transactional
    public GrievanceResponse resolve(Long id, ResolutionRequest request, User actor) {
        return close(id, GrievanceStatus.RESOLVED, request, actor);
    }

    @Transactional
    public GrievanceResponse dismiss(Long id, ResolutionRequest request, User actor) {
        return close(id, GrievanceStatus.DISMISSED, request, actor);
    }

    private GrievanceResponse close(Long id, GrievanceStatus status, ResolutionRequest request, User actor) {
        Grievance g = find(id);
        requireOpen(g);
        g.setStatus(status);
        g.setResolution(request.resolution());
        g.setResolvedBy(actor.getUsername());
        g.setResolvedAt(clock.instant());
        notifications.notify(g.getStaffProfile().getUser(), "Your grievance \"" + g.getSubject() + "\" has been "
                + status.name().toLowerCase() + ". See the response from HR.", "/my-cases");
        return save(g, actor);
    }

    private void requireOpen(Grievance g) {
        if (!OPEN.contains(g.getStatus())) {
            throw new IllegalArgumentException("This grievance is already " + g.getStatus().name().toLowerCase());
        }
    }

    private Grievance find(Long id) {
        return grievances.findById(id).orElseThrow(() -> new IllegalArgumentException("Grievance not found"));
    }

    private GrievanceResponse save(Grievance g, User actor) {
        g.setUpdatedBy(actor.getUsername());
        g.setUpdatedAt(Instant.now());
        return toResponse(grievances.save(g));
    }

    private GrievanceResponse toResponse(Grievance g) {
        StaffProfile p = g.getStaffProfile();
        return new GrievanceResponse(g.getId(), p.getId(), DisciplineService.staffName(p), p.getStaffNumber(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName(), g.getCategory(), g.getStatus(), g.getSubject(),
                g.getDescription(), g.getAgainstParty(), g.isConfidential(), g.getAssignedTo(), g.getResolution(),
                g.getResolvedBy(), g.getResolvedAt(), g.getCreatedAt());
    }
}
