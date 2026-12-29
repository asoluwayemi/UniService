package com.uniservice.dashboard.service;

import com.uniservice.appraisal.entity.AppraisalStatus;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.discipline.entity.CaseStatus;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.discipline.repository.DisciplinaryCaseRepository;
import com.uniservice.discipline.repository.GrievanceRepository;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.leave.service.LeaveRequestService;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.repository.ProfileChangeRequestRepository;
import com.uniservice.tenure.service.TenureService;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.training.entity.EnrollmentStatus;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Collects what is waiting for one person across modules: their own to-dos (answer a query, rate a course, renew a
 * document) and, for people who run a process, the size of its queue. Each source is read on its own, so one failing
 * module leaves the rest of the list intact.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PendingActionsService {

    static final int UPCOMING_TRAINING_DAYS = 14;
    static final int DOCUMENT_EXPIRY_DAYS = 60;

    private final StaffProfileRepository staffProfiles;
    private final DisciplinaryCaseRepository cases;
    private final GrievanceRepository grievances;
    private final TrainingEnrollmentRepository enrollments;
    private final SeparationRequestRepository separations;
    private final StaffDocumentRepository documents;
    private final AppraisalFormRepository appraisalForms;
    private final AppraisalService appraisals;
    private final LeaveRequestService leave;
    private final ProfileChangeRequestRepository profileChanges;
    private final TenureService tenure;
    private final com.uniservice.establishment.service.EstablishmentService establishment;
    private final com.uniservice.loans.service.LoanService loanService;
    private final com.uniservice.letters.service.LetterService letterService;
    private final com.uniservice.announcements.service.AnnouncementService announcementService;
    private final com.uniservice.idcards.service.IdCardService idCardService;
    private final com.uniservice.medical.service.MedicalService medicalService;
    private final com.uniservice.awards.service.LongServiceService longService;
    private final com.uniservice.committees.service.CommitteeService committeeService;
    private final com.uniservice.surveys.service.SurveyService surveyService;
    private final com.uniservice.overtime.service.OvertimeService overtimeService;
    private final com.uniservice.travel.service.TravelService travelService;
    private final com.uniservice.verification.service.VerificationService verificationService;
    private final com.uniservice.housing.service.HousingService housingService;
    private final com.uniservice.sabbatical.service.SabbaticalService sabbaticalService;
    private final com.uniservice.retirement.service.RetirementService retirementService;
    private final com.uniservice.helpdesk.service.HelpdeskService helpdeskService;
    private final com.uniservice.exitinterviews.service.ExitInterviewService exitInterviewService;
    private final com.uniservice.transport.service.TransportService transportService;
    private final com.uniservice.visitors.service.VisitorService visitorService;
    private final com.uniservice.goals.service.GoalService goalService;
    private final com.uniservice.feedback360.service.FeedbackService feedbackService;
    private final com.uniservice.cooperative.service.CooperativeService cooperativeService;
    private final com.uniservice.welfare.service.WelfareService welfareService;
    private final com.uniservice.research.service.GrantService grantService;
    private final com.uniservice.medical.service.HealthInsuranceService healthInsuranceService;
    private final com.uniservice.declarations.service.DeclarationService declarationService;
    private final com.uniservice.engagements.service.EngagementService engagementService;
    private final com.uniservice.onboarding.service.OnboardingService onboardingService;
    private final com.uniservice.speakup.service.SpeakUpService speakUpService;
    private final com.uniservice.roster.service.ShiftSwapService shiftSwapService;
    private final Clock clock;

    // No transaction here on purpose: a failing module must not mark a shared transaction rollback-only.
    public List<PendingAction> actionsFor(User user, Set<String> authorities) {
        LocalDate today = LocalDate.now(clock);
        List<PendingAction> out = new ArrayList<>();
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);

        profile.ifPresent(p -> {
            collect("discipline", out, list -> personalCases(p, today, list));
            collect("training", out, list -> personalTraining(p, today, list));
            collect("documents", out, list -> personalDocuments(p, today, list));
            collect("appraisal", out, list -> personalAppraisals(p, today, list));
        });
        collect("announcements", out, list -> announcementService.awaitingAcknowledgement(user).forEach(title -> list.add(
                PendingAction.item("Announcements", "Read and confirm: " + title,
                        "This announcement asks you to confirm you have read it", "/announcements", null, today))));
        collect("committees", out, list -> committeeService.openActionsFor(user).forEach(a -> list.add(PendingAction.item(
                "Committees", "Action: " + a.description(), "From " + a.committeeName() + ", " + a.meetingTitle(),
                "/my-committees", a.dueOn(), today))));
        collect("surveys", out, list -> surveyService.awaitingResponse(user).forEach(s -> list.add(
                PendingAction.item("Surveys", "Answer the " + (s.kind() == com.uniservice.surveys.entity.SurveyKind.POLL ? "poll" : "survey") + ": " + s.title(),
                        "Open until " + s.closesOn() + (s.anonymous() ? ". Your answers are anonymous." : ""), "/surveys", s.closesOn(), today))));
        collect("leave", out, list -> leaveActions(user, today, list));
        collect("overtime", out, list -> queue(list, "Overtime", "Overtime claims to decide", "/overtime/approvals", overtimeService.countAwaitingDecision(user)));
        collect("appraisal review", out, list -> appraisals.listPendingMyAction(user).forEach(a -> list.add(PendingAction.item(
                "Appraisal", "Review " + a.staffFullName() + "'s " + a.cycleYear() + " appraisal",
                label(a.status().name()), "/appraisals/" + a.id(), null, today))));
        collect("hr queues", out, list -> hrQueues(authorities, list));
        collect("travel", out, list -> list.addAll(travelService.pendingActions(user, authorities)));
        collect("verification", out, list -> list.addAll(verificationService.pendingActions(user, authorities)));
        collect("housing", out, list -> list.addAll(housingService.pendingActions(user, authorities)));
        collect("sabbatical", out, list -> list.addAll(sabbaticalService.pendingActions(user, authorities)));
        collect("retirement", out, list -> list.addAll(retirementService.pendingActions(user, authorities)));
        collect("helpdesk", out, list -> list.addAll(helpdeskService.pendingActions(user, authorities)));
        collect("transport", out, list -> list.addAll(transportService.pendingActions(user, authorities)));
        collect("visitors", out, list -> list.addAll(visitorService.pendingActions(user, authorities)));
        collect("goals", out, list -> list.addAll(goalService.pendingActions(user)));
        collect("360 feedback", out, list -> list.addAll(feedbackService.pendingActions(user)));
        collect("cooperative", out, list -> list.addAll(cooperativeService.pendingActions(user, authorities)));
        collect("welfare", out, list -> list.addAll(welfareService.pendingActions(user, authorities)));
        collect("research", out, list -> list.addAll(grantService.pendingActions(user, authorities)));
        collect("declarations", out, list -> list.addAll(declarationService.pendingActions(user, authorities)));
        collect("engagements", out, list -> list.addAll(engagementService.pendingActions(user, authorities)));
        collect("onboarding", out, list -> list.addAll(onboardingService.pendingActions(user, authorities)));
        collect("speak up", out, list -> list.addAll(speakUpService.pendingActions(user, authorities)));
        collect("rosters", out, list -> list.addAll(shiftSwapService.pendingActions(user, authorities)));
        collect("exit interview", out, list -> exitInterviewService.awaitingResponse(user).forEach(i -> list.add(PendingAction.item(
                "Exit", "Answer your exit questionnaire", "Optional and confidential. Please answer before your last day.",
                "/my-exit-interview", i.lastWorkingDay(), today))));
        if (authorities.contains("EXIT_INTERVIEW_VIEW")) {
            collect("exit interviews", out, list -> queue(list, "Exits", "Leavers who have not answered the exit questionnaire", "/exit-interviews", exitInterviewService.countAwaitingResponse()));
        }
        if (authorities.contains("STAFF_WRITE")) {
            collect("tenure", out, list -> tenureQueues(list));
        }

        out.sort(Comparator.comparing(PendingAction::overdue).reversed()
                .thenComparing(a -> a.dueDate() == null ? LocalDate.MAX : a.dueDate())
                .thenComparing(PendingAction::title));
        return out;
    }

    private void personalCases(StaffProfile p, LocalDate today, List<PendingAction> list) {
        cases.findByStaffProfileOrderByCreatedAtDesc(p).forEach(c -> {
            if (c.getStatus() == CaseStatus.QUERY_ISSUED) {
                list.add(PendingAction.item("Conduct", "Respond to query #" + c.getId(),
                        "Your written response is due by " + c.getResponseDueDate(), "/my-cases", c.getResponseDueDate(), today));
            } else if (c.getStatus() == CaseStatus.HEARING_SCHEDULED && c.getHearingDate() != null && !c.getHearingDate().isBefore(today)) {
                list.add(PendingAction.item("Conduct", "Disciplinary hearing for case #" + c.getId(),
                        "Scheduled for " + c.getHearingDate(), "/my-cases", c.getHearingDate(), today));
            }
        });
    }

    private void personalTraining(StaffProfile p, LocalDate today, List<PendingAction> list) {
        enrollments.findByStaffProfileOrderByCreatedAtDesc(p).forEach(e -> {
            var program = e.getProgram();
            if (e.getStatus() == EnrollmentStatus.ATTENDED && e.getRating() == null) {
                list.add(PendingAction.item("Training", "Rate " + program.getTitle(),
                        "Tell HR how useful the training was", "/my-training", null, today));
            } else if (e.getStatus() == EnrollmentStatus.APPROVED && !program.getStartDate().isBefore(today)
                    && ChronoUnit.DAYS.between(today, program.getStartDate()) <= UPCOMING_TRAINING_DAYS) {
                String where = program.getLocation() == null ? "" : " at " + program.getLocation();
                list.add(PendingAction.item("Training", program.getTitle() + " starts soon",
                        "Starts " + program.getStartDate() + where, "/my-training", program.getStartDate(), today));
            }
        });
    }

    private void personalDocuments(StaffProfile p, LocalDate today, List<PendingAction> list) {
        LocalDate horizon = today.plusDays(DOCUMENT_EXPIRY_DAYS);
        documents.findByStaffProfileOrderByCreatedAtDesc(p).stream()
                .filter(d -> d.getExpiryDate() != null && !d.getExpiryDate().isAfter(horizon))
                .forEach(d -> list.add(PendingAction.item("Documents",
                        (d.getExpiryDate().isBefore(today) ? "Expired: " : "Renew soon: ") + d.getTitle(),
                        "Expiry date " + d.getExpiryDate() + ". Send HR the renewed document.", "/my-documents",
                        d.getExpiryDate(), today)));
    }

    private void personalAppraisals(StaffProfile p, LocalDate today, List<PendingAction> list) {
        appraisalForms.findByStaffProfileOrderByCreatedAtDesc(p).forEach(f -> {
            if (f.getStatus() == AppraisalStatus.STAFF_DRAFT) {
                list.add(PendingAction.item("Appraisal", "Complete your " + f.getCycle().getYear() + " appraisal form",
                        "Fill in and submit it to your unit head", "/appraisals/" + f.getId(), null, today));
            } else if (f.getStatus() == AppraisalStatus.AWAITING_STAFF_COUNTER_COMMENT) {
                list.add(PendingAction.item("Appraisal", "Add your comment to your " + f.getCycle().getYear() + " appraisal",
                        "Your unit head has scored it", "/appraisals/" + f.getId(), null, today));
            }
        });
    }

    private void leaveActions(User user, LocalDate today, List<PendingAction> list) {
        leave.handovers(user).stream()
                .filter(r -> "PENDING".equals(r.handoverStatus()))
                .forEach(r -> list.add(PendingAction.item("Leave", "Accept leave handover from " + r.staffName(),
                        r.startDate() + " to " + r.endDate(), "/leave", r.startDate(), today)));
        int toReview = leave.pending(user).size();
        if (toReview > 0) {
            list.add(PendingAction.queue("Leave", "Leave requests to review", "/leave", toReview));
        }
    }

    private void hrQueues(Set<String> authorities, List<PendingAction> list) {
        if (authorities.contains("STAFF_WRITE")) {
            queue(list, "Records", "Profile change requests to review", "/profile-changes", profileChanges.countByStatus(ChangeStatus.PENDING));
        }
        if (authorities.contains("TRAINING_MANAGE")) {
            queue(list, "Training", "Training requests to review", "/training", enrollments.countByStatus(EnrollmentStatus.REQUESTED));
        }
        if (authorities.contains("DISCIPLINE_MANAGE")) {
            queue(list, "Conduct", "Query responses awaiting a hearing or decision", "/discipline", cases.countByStatus(CaseStatus.RESPONDED));
            queue(list, "Conduct", "Appeals to decide", "/discipline", cases.countByStatus(CaseStatus.APPEALED));
            queue(list, "Conduct", "New grievances", "/discipline", grievances.countByStatus(GrievanceStatus.SUBMITTED));
        }
        if (authorities.contains("PAYROLL_MANAGE")) {
            queue(list, "Payroll", "Loan requests to decide", "/loans", loanService.countRequested());
        }
        if (authorities.contains("LETTER_MANAGE")) {
            queue(list, "Letters", "Letter requests to issue", "/letters", letterService.countRequested());
        }
        if (authorities.contains("COMMITTEE_MANAGE")) {
            queue(list, "Committees", "Committee terms ending within " + com.uniservice.committees.service.CommitteeService.TERM_ENDING_DAYS + " days", "/committees", committeeService.countTermsEnding());
        }
        if (authorities.contains("ID_CARD_MANAGE")) {
            queue(list, "ID cards", "ID card requests to issue", "/id-cards", idCardService.countRequested());
        }
        if (authorities.contains("MEDICAL_MANAGE")) {
            queue(list, "Medical", "Fitness-for-duty checks overdue", "/medical", medicalService.countOverdueChecks());
            queue(list, "Medical", "Fitness-for-duty checks due in the next 30 days", "/medical", medicalService.countChecksDueSoon());
        }
        if (authorities.contains("MEDICAL_MANAGE") || authorities.contains("ROLE_HR_ADMIN")) {
            queue(list, "Medical", "Health-insurance dependant changes to approve", "/medical", medicalService.countDependantRequests());
        }
        if (authorities.contains("HEALTH_INSURANCE_MANAGE")) {
            queue(list, "Health insurance", "Provider changes to approve", "/health-insurance", healthInsuranceService.countPendingProviderChanges());
            queue(list, "Health insurance", "Enrolments waiting for card numbers", "/health-insurance", healthInsuranceService.countAwaitingCards());
            queue(list, "Health insurance", "Members with a manual health deduction too", "/health-insurance", healthInsuranceService.countDeductionConflicts());
        }
        if (authorities.contains("AWARD_MANAGE")) {
            queue(list, "Long service", "Service milestones reached without an award", "/long-service", longService.countDueWithoutAward());
        }
        if (authorities.contains("SEPARATION_MANAGE")) {
            queue(list, "Exits", "Resignations and retirements to review", "/offboarding", separations.countByStatus(SeparationStatus.SUBMITTED));
            queue(list, "Exits", "Exits in clearance", "/offboarding", separations.countByStatus(SeparationStatus.APPROVED));
        }
    }

    private void tenureQueues(List<PendingAction> list) {
        var counts = tenure.counts();
        queue(list, "Appointments", "Probations ending: confirm or extend", "/tenure", counts.probationDue());
        queue(list, "Appointments", "Contracts ending soon", "/tenure", counts.contractsEnding());
        queue(list, "Appointments", "Retirements due with no exit case yet", "/tenure", counts.retirementsWithoutExit());
        queue(list, "Establishment", "Posts with more staff than approved", "/establishment", establishment.postsOver());
    }

    private static void queue(List<PendingAction> list, String category, String title, String link, long count) {
        if (count > 0) list.add(PendingAction.queue(category, title, link, count));
    }

    /** Runs one source; a failure is logged and skipped so the dashboard still shows everything else. */
    private static void collect(String source, List<PendingAction> out, Consumer<List<PendingAction>> reader) {
        List<PendingAction> part = new ArrayList<>();
        try {
            reader.accept(part);
            out.addAll(part);
        } catch (RuntimeException e) {
            log.warn("Could not read pending {} actions: {}", source, e.getMessage());
        }
    }

    private static String label(String value) {
        String words = value.toLowerCase().replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
