package com.uniservice.training.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.training.dto.TrainingDtos.*;
import com.uniservice.training.entity.*;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import com.uniservice.training.repository.TrainingProgramRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class TrainingService {

    private static final List<EnrollmentStatus> UNDECIDED = List.of(EnrollmentStatus.REQUESTED, EnrollmentStatus.APPROVED);

    private final TrainingProgramRepository programs;
    private final TrainingEnrollmentRepository enrollments;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff self service ----

    /** Open programmes that have not started yet, soonest first. */
    @Transactional(readOnly = true)
    public List<ProgramResponse> upcoming() {
        return programs.findByStatusAndStartDateAfterOrderByStartDateAsc(ProgramStatus.OPEN, today())
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public EnrollmentResponse request(Long programId, EnrollmentRequest request, User user) {
        StaffProfile profile = staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
        TrainingProgram program = findProgram(programId);
        requireNotStarted(program);
        TrainingEnrollment e = enroll(program, profile, false, request.justification(), user);
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, staffName(profile) + " requested a place on \"" + program.getTitle() + "\"", "/training");
        }
        return toResponse(e);
    }

    @Transactional(readOnly = true)
    public List<EnrollmentResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(p -> enrollments.findByStaffProfileOrderByCreatedAtDesc(p).stream().map(this::toResponse).toList())
                .orElse(List.of());
    }

    @Transactional
    public EnrollmentResponse withdraw(Long id, User user) {
        TrainingEnrollment e = findOwn(id, user);
        if (!UNDECIDED.contains(e.getStatus())) {
            throw new IllegalArgumentException("Only a pending or approved place can be withdrawn");
        }
        requireNotStarted(e.getProgram());
        e.setStatus(EnrollmentStatus.WITHDRAWN);
        return save(e, user);
    }

    @Transactional
    public EnrollmentResponse feedback(Long id, FeedbackRequest request, User user) {
        TrainingEnrollment e = findOwn(id, user);
        if (e.getStatus() != EnrollmentStatus.ATTENDED) {
            throw new IllegalArgumentException("Feedback can only be given for training you attended");
        }
        e.setRating(request.rating());
        e.setFeedback(request.feedback());
        return save(e, user);
    }

    // ---- HR: programmes ----

    @Transactional(readOnly = true)
    public List<ProgramResponse> listPrograms(ProgramStatus status) {
        return (status == null ? programs.findAllByOrderByStartDateDesc() : programs.findByStatusOrderByStartDateDesc(status))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public ProgramResponse createProgram(ProgramRequest request, User actor) {
        TrainingProgram p = new TrainingProgram();
        apply(p, request);
        p.setCreatedBy(actor.getUsername());
        return saveProgram(p, actor);
    }

    @Transactional
    public ProgramResponse updateProgram(Long id, ProgramRequest request, User actor) {
        TrainingProgram p = findProgram(id);
        requireOpen(p);
        if (request.capacity() != null) {
            long seated = enrollments.countByProgramAndStatusIn(p, EnrollmentStatus.SEATED);
            if (request.capacity() < seated) {
                throw new IllegalArgumentException("Capacity cannot be below the " + seated + " place(s) already approved");
            }
        }
        apply(p, request);
        return saveProgram(p, actor);
    }

    /** Calls the programme off; everyone still pending or approved is told it is cancelled. */
    @Transactional
    public ProgramResponse cancelProgram(Long id, ReviewRequest review, User actor) {
        TrainingProgram p = findProgram(id);
        requireOpen(p);
        p.setStatus(ProgramStatus.CANCELLED);
        for (TrainingEnrollment e : enrollments.findByProgramAndStatusIn(p, UNDECIDED)) {
            e.setStatus(EnrollmentStatus.CANCELLED);
            e.setReviewComment(review.comment());
            save(e, actor);
            notifications.notify(e.getStaffProfile().getUser(), "\"" + p.getTitle() + "\" has been cancelled"
                    + (blank(review.comment()) ? "." : ": " + review.comment()), "/my-training");
        }
        return saveProgram(p, actor);
    }

    /** Closes the programme once it has ended and every request is decided and every attendee marked. */
    @Transactional
    public ProgramResponse completeProgram(Long id, User actor) {
        TrainingProgram p = findProgram(id);
        requireOpen(p);
        if (p.getEndDate().isAfter(today())) {
            throw new IllegalArgumentException("The programme has not ended yet");
        }
        long pending = enrollments.countByProgramAndStatus(p, EnrollmentStatus.REQUESTED);
        if (pending > 0) {
            throw new IllegalArgumentException(pending + " request(s) are still awaiting a decision");
        }
        long unmarked = enrollments.countByProgramAndStatus(p, EnrollmentStatus.APPROVED);
        if (unmarked > 0) {
            throw new IllegalArgumentException(unmarked + " participant(s) have no attendance recorded");
        }
        p.setStatus(ProgramStatus.COMPLETED);
        return saveProgram(p, actor);
    }

    // ---- HR: participants ----

    @Transactional(readOnly = true)
    public List<EnrollmentResponse> participants(Long programId) {
        return enrollments.findByProgramOrderByCreatedAtAsc(findProgram(programId)).stream().map(this::toResponse).toList();
    }

    /** HR puts staff on a programme directly; their places are approved at once. */
    @Transactional
    public List<EnrollmentResponse> nominate(Long programId, NominateRequest request, User actor) {
        TrainingProgram program = findProgram(programId);
        requireOpen(program);
        List<Long> ids = request.staffProfileIds().stream().distinct().toList();
        long seated = enrollments.countByProgramAndStatusIn(program, EnrollmentStatus.SEATED);
        if (program.getCapacity() != null && seated + ids.size() > program.getCapacity()) {
            throw new IllegalArgumentException("Only " + Math.max(0, program.getCapacity() - seated) + " place(s) are left");
        }
        return ids.stream().map(staffId -> {
            StaffProfile profile = staffProfiles.findById(staffId)
                    .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
            TrainingEnrollment e = enroll(program, profile, true, null, actor);
            markReviewed(e, EnrollmentStatus.APPROVED, null, actor);
            notifications.notify(profile.getUser(), "You have been nominated for \"" + program.getTitle() + "\" starting "
                    + program.getStartDate(), "/my-training");
            return save(e, actor);
        }).toList();
    }

    @Transactional
    public EnrollmentResponse approve(Long enrollmentId, ReviewRequest review, User actor) {
        TrainingEnrollment e = findEnrollment(enrollmentId);
        requireOpen(e.getProgram());
        if (e.getStatus() != EnrollmentStatus.REQUESTED) {
            throw new IllegalArgumentException("Only a pending request can be approved");
        }
        TrainingProgram p = e.getProgram();
        if (p.getCapacity() != null && enrollments.countByProgramAndStatusIn(p, EnrollmentStatus.SEATED) >= p.getCapacity()) {
            throw new IllegalArgumentException("The programme is full");
        }
        markReviewed(e, EnrollmentStatus.APPROVED, review.comment(), actor);
        notifications.notify(e.getStaffProfile().getUser(), "Your place on \"" + p.getTitle() + "\" has been approved", "/my-training");
        return save(e, actor);
    }

    @Transactional
    public EnrollmentResponse reject(Long enrollmentId, ReviewRequest review, User actor) {
        TrainingEnrollment e = findEnrollment(enrollmentId);
        if (e.getStatus() != EnrollmentStatus.REQUESTED) {
            throw new IllegalArgumentException("Only a pending request can be rejected");
        }
        markReviewed(e, EnrollmentStatus.REJECTED, review.comment(), actor);
        notifications.notify(e.getStaffProfile().getUser(), "Your request for \"" + e.getProgram().getTitle() + "\" was not approved"
                + (blank(review.comment()) ? "." : ": " + review.comment()), "/my-training");
        return save(e, actor);
    }

    /** Marks an approved participant as attended (optionally with a certificate number) or a no-show; can be corrected. */
    @Transactional
    public EnrollmentResponse recordAttendance(Long enrollmentId, AttendanceRequest request, User actor) {
        TrainingEnrollment e = findEnrollment(enrollmentId);
        requireOpen(e.getProgram());
        if (!EnrollmentStatus.SEATED.contains(e.getStatus())) {
            throw new IllegalArgumentException("Attendance can only be recorded for an approved participant");
        }
        if (e.getProgram().getStartDate().isAfter(today())) {
            throw new IllegalArgumentException("The programme has not started yet");
        }
        e.setStatus(request.attended() ? EnrollmentStatus.ATTENDED : EnrollmentStatus.NO_SHOW);
        e.setCertificateNumber(request.attended() ? request.certificateNumber() : null);
        e.setAttendanceRecordedBy(actor.getUsername());
        e.setAttendanceRecordedAt(clock.instant());
        return save(e, actor);
    }

    /** Training a staff member attended, with total hours, for their record and appraisal or promotion reviews. */
    @Transactional(readOnly = true)
    public TrainingHistoryResponse history(Long staffProfileId) {
        StaffProfile profile = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        List<EnrollmentResponse> attended = enrollments.findByStaffProfileOrderByCreatedAtDesc(profile).stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.ATTENDED).map(this::toResponse).toList();
        int hours = attended.stream().mapToInt(EnrollmentResponse::durationHours).sum();
        return new TrainingHistoryResponse(attended.size(), hours, attended);
    }

    // ---- helpers ----

    private TrainingEnrollment enroll(TrainingProgram program, StaffProfile profile, boolean byHr, String justification, User actor) {
        requireOpen(program);
        if (profile.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException(staffName(profile) + " has separated from the university");
        }
        if (enrollments.existsByProgramAndStaffProfileAndStatusIn(program, profile, EnrollmentStatus.ACTIVE)) {
            throw new IllegalArgumentException(staffName(profile) + " already has a place or a pending request on this programme");
        }
        TrainingEnrollment e = TrainingEnrollment.builder().program(program).staffProfile(profile)
                .nominatedByHr(byHr).justification(justification).build();
        e.setCreatedBy(actor.getUsername());
        e.setUpdatedBy(actor.getUsername());
        return enrollments.save(e);
    }

    private void markReviewed(TrainingEnrollment e, EnrollmentStatus status, String comment, User actor) {
        e.setStatus(status);
        e.setReviewedBy(actor.getUsername());
        e.setReviewedAt(clock.instant());
        e.setReviewComment(comment);
    }

    private static void apply(TrainingProgram p, ProgramRequest r) {
        if (r.endDate().isBefore(r.startDate())) {
            throw new IllegalArgumentException("The end date cannot be before the start date");
        }
        p.setTitle(r.title().trim());
        p.setTrainingType(r.trainingType());
        p.setProvider(r.provider());
        p.setDescription(r.description());
        p.setLocation(r.location());
        p.setStartDate(r.startDate());
        p.setEndDate(r.endDate());
        p.setDurationHours(r.durationHours());
        p.setCapacity(r.capacity());
        p.setCostPerParticipant(r.costPerParticipant());
    }

    private void requireOpen(TrainingProgram p) {
        if (p.getStatus() != ProgramStatus.OPEN) {
            throw new IllegalArgumentException("The programme is " + p.getStatus().name().toLowerCase());
        }
    }

    private void requireNotStarted(TrainingProgram p) {
        if (!p.getStartDate().isAfter(today())) {
            throw new IllegalArgumentException("The programme has already started");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private ProgramResponse saveProgram(TrainingProgram p, User actor) {
        p.setUpdatedBy(actor.getUsername());
        p.setUpdatedAt(Instant.now());
        return toResponse(programs.save(p));
    }

    private EnrollmentResponse save(TrainingEnrollment e, User actor) {
        e.setUpdatedBy(actor.getUsername());
        e.setUpdatedAt(Instant.now());
        return toResponse(enrollments.save(e));
    }

    private TrainingProgram findProgram(Long id) {
        return programs.findById(id).orElseThrow(() -> new IllegalArgumentException("Training programme not found"));
    }

    private TrainingEnrollment findEnrollment(Long id) {
        return enrollments.findById(id).orElseThrow(() -> new IllegalArgumentException("Training request not found"));
    }

    private TrainingEnrollment findOwn(Long id, User user) {
        TrainingEnrollment e = findEnrollment(id);
        if (!e.getStaffProfile().getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Not your training request");
        }
        return e;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String staffName(StaffProfile p) {
        return p.getUser().getFirstName() + " " + p.getUser().getLastName();
    }

    private ProgramResponse toResponse(TrainingProgram p) {
        List<TrainingEnrollment> all = p.getId() == null ? List.of() : enrollments.findByProgramOrderByCreatedAtAsc(p);
        long seated = all.stream().filter(e -> EnrollmentStatus.SEATED.contains(e.getStatus())).count();
        long pending = all.stream().filter(e -> e.getStatus() == EnrollmentStatus.REQUESTED).count();
        long attended = all.stream().filter(e -> e.getStatus() == EnrollmentStatus.ATTENDED).count();
        Double rating = all.stream().map(TrainingEnrollment::getRating).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).average().stream().boxed().findFirst().orElse(null);
        return new ProgramResponse(p.getId(), p.getTitle(), p.getTrainingType(), p.getProvider(), p.getDescription(),
                p.getLocation(), p.getStartDate(), p.getEndDate(), p.getDurationHours(), p.getCapacity(),
                p.getCostPerParticipant(), p.getStatus(), seated, pending, attended, rating);
    }

    private EnrollmentResponse toResponse(TrainingEnrollment e) {
        TrainingProgram p = e.getProgram();
        StaffProfile s = e.getStaffProfile();
        return new EnrollmentResponse(e.getId(), p.getId(), p.getTitle(), p.getTrainingType(), p.getProvider(),
                p.getStartDate(), p.getEndDate(), p.getDurationHours(), p.getStatus(), s.getId(), staffName(s),
                s.getStaffNumber(), s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), e.getStatus(),
                e.isNominatedByHr(), e.getJustification(), e.getCreatedAt(), e.getReviewedBy(), e.getReviewedAt(),
                e.getReviewComment(), e.getCertificateNumber(), e.getRating(), e.getFeedback());
    }
}
