package com.uniservice.dashboard;

import com.uniservice.appraisal.entity.AppraisalCycle;
import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.entity.AppraisalStatus;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.dashboard.service.PendingActionsService;
import com.uniservice.discipline.entity.CaseStatus;
import com.uniservice.discipline.entity.DisciplinaryCase;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.discipline.repository.DisciplinaryCaseRepository;
import com.uniservice.discipline.repository.GrievanceRepository;
import com.uniservice.documents.entity.StaffDocument;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.leave.dto.LeaveRequestResponse;
import com.uniservice.leave.service.LeaveRequestService;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.repository.ProfileChangeRequestRepository;
import com.uniservice.tenure.dto.TenureDtos.TenureCounts;
import com.uniservice.tenure.service.TenureService;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.training.entity.EnrollmentStatus;
import com.uniservice.training.entity.TrainingEnrollment;
import com.uniservice.training.entity.TrainingProgram;
import com.uniservice.training.repository.TrainingEnrollmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT) // every source is stubbed empty; each test fills in the ones it checks
class PendingActionsServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock private StaffProfileRepository staffProfiles;
    @Mock private DisciplinaryCaseRepository cases;
    @Mock private GrievanceRepository grievances;
    @Mock private TrainingEnrollmentRepository enrollments;
    @Mock private SeparationRequestRepository separations;
    @Mock private StaffDocumentRepository documents;
    @Mock private AppraisalFormRepository appraisalForms;
    @Mock private AppraisalService appraisals;
    @Mock private LeaveRequestService leave;
    @Mock private ProfileChangeRequestRepository profileChanges;
    @Mock private TenureService tenure;
    @Mock private com.uniservice.establishment.service.EstablishmentService establishment;
    @Mock private com.uniservice.loans.service.LoanService loanService;
    @Mock private com.uniservice.letters.service.LetterService letterService;
    @Mock private com.uniservice.announcements.service.AnnouncementService announcementService;
    @Mock private com.uniservice.idcards.service.IdCardService idCardService;
    @Mock private com.uniservice.medical.service.MedicalService medicalService;
    @Mock private com.uniservice.awards.service.LongServiceService longService;
    @Mock private com.uniservice.committees.service.CommitteeService committeeService;
    @Mock private com.uniservice.surveys.service.SurveyService surveyService;
    @Mock private com.uniservice.overtime.service.OvertimeService overtimeService;
    @Mock private com.uniservice.travel.service.TravelService travelService;
    @Mock private com.uniservice.verification.service.VerificationService verificationService;
    @Mock private com.uniservice.housing.service.HousingService housingService;
    @Mock private com.uniservice.sabbatical.service.SabbaticalService sabbaticalService;
    @Mock private com.uniservice.retirement.service.RetirementService retirementService;
    @Mock private com.uniservice.research.service.GrantService grantService;
    @Mock private com.uniservice.medical.service.HealthInsuranceService healthInsuranceService;
    @Mock private com.uniservice.engagements.service.EngagementService engagementService;
    @Mock private com.uniservice.speakup.service.SpeakUpService speakUpService;
    @Mock private com.uniservice.helpdesk.service.HelpdeskService helpdeskService;
    @Mock private com.uniservice.goals.service.GoalService goalService;
    @Mock private com.uniservice.feedback360.service.FeedbackService feedbackService;
    @Mock private com.uniservice.exitinterviews.service.ExitInterviewService exitInterviewService;
    @Mock private com.uniservice.transport.service.TransportService transportService;
    @Mock private com.uniservice.visitors.service.VisitorService visitorService;
    @Mock private com.uniservice.cooperative.service.CooperativeService cooperativeService;
    @Mock private com.uniservice.welfare.service.WelfareService welfareService;
    @Mock private com.uniservice.declarations.service.DeclarationService declarationService;
    @Mock private com.uniservice.onboarding.service.OnboardingService onboardingService;
    @Mock private com.uniservice.roster.service.ShiftSwapService shiftSwapService;

    private PendingActionsService service;
    private User user;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new PendingActionsService(staffProfiles, cases, grievances, enrollments, separations, documents,
                appraisalForms, appraisals, leave, profileChanges, tenure, establishment, loanService, letterService, announcementService, idCardService, medicalService, longService, committeeService, surveyService, overtimeService, travelService, verificationService, housingService, sabbaticalService, retirementService, helpdeskService, exitInterviewService, transportService, visitorService, goalService, feedbackService, cooperativeService, welfareService, grantService, healthInsuranceService, declarationService, engagementService, onboardingService, speakUpService, shiftSwapService, clock);
        user = new User();
        user.setId(7L);
        profile = new StaffProfile();
        profile.setId(10L);
        when(staffProfiles.findByUser(user)).thenReturn(Optional.of(profile));
        when(cases.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(enrollments.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(documents.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(appraisalForms.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of());
        when(leave.handovers(user)).thenReturn(List.of());
        when(leave.pending(user)).thenReturn(List.of());
        when(appraisals.listPendingMyAction(user)).thenReturn(List.of());
    }

    @Test
    void nothingPending_givesAnEmptyList() {
        assertThat(service.actionsFor(user, Set.of())).isEmpty();
    }

    @Test
    void openQuery_isListedWithItsDeadline_andFlaggedOnceOverdue() {
        DisciplinaryCase due = DisciplinaryCase.builder().staffProfile(profile).status(CaseStatus.QUERY_ISSUED)
                .responseDueDate(TODAY.plusDays(3)).build();
        due.setId(1L);
        DisciplinaryCase late = DisciplinaryCase.builder().staffProfile(profile).status(CaseStatus.QUERY_ISSUED)
                .responseDueDate(TODAY.minusDays(1)).build();
        late.setId(2L);
        when(cases.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(due, late));

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).extracting(PendingAction::title).containsExactly("Respond to query #2", "Respond to query #1");
        assertThat(actions.get(0).overdue()).isTrue();
        assertThat(actions.get(1).overdue()).isFalse();
        assertThat(actions.get(1).link()).isEqualTo("/my-cases");
    }

    @Test
    void training_asksForARatingAfterAttending_andFlagsCoursesStartingWithinTwoWeeks() {
        TrainingProgram past = TrainingProgram.builder().title("Excel basics").startDate(TODAY.minusDays(30)).endDate(TODAY.minusDays(29)).build();
        TrainingProgram soon = TrainingProgram.builder().title("First aid").location("Senate Hall").startDate(TODAY.plusDays(5)).endDate(TODAY.plusDays(5)).build();
        TrainingProgram later = TrainingProgram.builder().title("Leadership").startDate(TODAY.plusDays(40)).endDate(TODAY.plusDays(41)).build();
        when(enrollments.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(
                TrainingEnrollment.builder().program(past).staffProfile(profile).status(EnrollmentStatus.ATTENDED).build(),
                TrainingEnrollment.builder().program(soon).staffProfile(profile).status(EnrollmentStatus.APPROVED).build(),
                TrainingEnrollment.builder().program(later).staffProfile(profile).status(EnrollmentStatus.APPROVED).build()));

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).extracting(PendingAction::title).containsExactlyInAnyOrder("Rate Excel basics", "First aid starts soon");
        assertThat(actions).filteredOn(a -> a.title().startsWith("First aid")).first()
                .satisfies(a -> assertThat(a.detail()).contains("Senate Hall"));
    }

    @Test
    void documents_expiringWithinSixtyDaysOrAlreadyExpired_areListed() {
        when(documents.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(
                StaffDocument.builder().staffProfile(profile).title("Passport").expiryDate(TODAY.minusDays(2)).build(),
                StaffDocument.builder().staffProfile(profile).title("Practising licence").expiryDate(TODAY.plusDays(30)).build(),
                StaffDocument.builder().staffProfile(profile).title("Medical report").expiryDate(TODAY.plusDays(200)).build(),
                StaffDocument.builder().staffProfile(profile).title("Degree certificate").build()));

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).extracting(PendingAction::title).containsExactly("Expired: Passport", "Renew soon: Practising licence");
    }

    @Test
    void ownAppraisal_inDraftOrAwaitingComment_isListed() {
        AppraisalCycle cycle = AppraisalCycle.builder().year(2026).build();
        AppraisalForm draft = AppraisalForm.builder().cycle(cycle).staffProfile(profile).status(AppraisalStatus.STAFF_DRAFT).build();
        draft.setId(5L);
        when(appraisalForms.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(draft));

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("Complete your 2026 appraisal form");
            assertThat(a.link()).isEqualTo("/appraisals/5");
        });
    }

    @Test
    void leave_listsPendingHandoversAndTheReviewQueue() {
        LeaveRequestResponse handover = mock(LeaveRequestResponse.class);
        when(handover.handoverStatus()).thenReturn("PENDING");
        when(handover.staffName()).thenReturn("Ada Obi");
        when(handover.startDate()).thenReturn(TODAY.plusDays(7));
        when(handover.endDate()).thenReturn(TODAY.plusDays(20));
        LeaveRequestResponse accepted = mock(LeaveRequestResponse.class);
        when(accepted.handoverStatus()).thenReturn("ACCEPTED");
        when(leave.handovers(user)).thenReturn(List.of(handover, accepted));
        when(leave.pending(user)).thenReturn(List.of(mock(LeaveRequestResponse.class), mock(LeaveRequestResponse.class)));

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).extracting(PendingAction::title)
                .containsExactly("Accept leave handover from Ada Obi", "Leave requests to review");
        assertThat(actions.get(1).count()).isEqualTo(2);
    }

    @Test
    void overtime_showsTheHeadsQueueOfClaimsToDecide() {
        when(overtimeService.countAwaitingDecision(user)).thenReturn(3);

        List<PendingAction> actions = service.actionsFor(user, Set.of());

        assertThat(actions).extracting(PendingAction::title).containsExactly("Overtime claims to decide");
        assertThat(actions.get(0).count()).isEqualTo(3);
        assertThat(actions.get(0).link()).isEqualTo("/overtime/approvals");
    }

    @Test
    void hrQueues_appearOnlyForTheMatchingPermission_andOnlyWhenNotEmpty() {
        when(enrollments.countByStatus(EnrollmentStatus.REQUESTED)).thenReturn(4L);
        when(cases.countByStatus(CaseStatus.RESPONDED)).thenReturn(1L);
        when(cases.countByStatus(CaseStatus.APPEALED)).thenReturn(0L);
        when(grievances.countByStatus(GrievanceStatus.SUBMITTED)).thenReturn(2L);
        when(separations.countByStatus(SeparationStatus.SUBMITTED)).thenReturn(3L);

        List<PendingAction> trainingOnly = service.actionsFor(user, Set.of("TRAINING_MANAGE"));
        assertThat(trainingOnly).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("Training requests to review");
            assertThat(a.count()).isEqualTo(4);
        });

        List<PendingAction> discipline = service.actionsFor(user, Set.of("DISCIPLINE_MANAGE"));
        assertThat(discipline).extracting(PendingAction::title)
                .containsExactlyInAnyOrder("Query responses awaiting a hearing or decision", "New grievances");
        verify(separations, never()).countByStatus(any());

        when(profileChanges.countByStatus(ChangeStatus.PENDING)).thenReturn(3L);
        when(tenure.counts()).thenReturn(new TenureCounts(2, 0, 1));
        when(establishment.postsOver()).thenReturn(1L);
        assertThat(service.actionsFor(user, Set.of("STAFF_WRITE"))).extracting(PendingAction::title)
                .containsExactlyInAnyOrder("Profile change requests to review", "Probations ending: confirm or extend",
                        "Retirements due with no exit case yet", "Posts with more staff than approved");
    }

    @Test
    void healthInsuranceQueues_showOnlyToHealthInsuranceManagers() {
        when(healthInsuranceService.countPendingProviderChanges()).thenReturn(3L);
        when(healthInsuranceService.countAwaitingCards()).thenReturn(0L);
        when(healthInsuranceService.countDeductionConflicts()).thenReturn(1L);

        assertThat(service.actionsFor(user, Set.of("HEALTH_INSURANCE_MANAGE"))).extracting(PendingAction::title)
                .containsExactlyInAnyOrder("Provider changes to approve", "Members with a manual health deduction too");
        assertThat(service.actionsFor(user, Set.of("STAFF_READ"))).isEmpty();
    }

    @Test
    void medicalQueues_showDueChecksToMedicalStaff_andDependantChangesToHrToo() {
        when(medicalService.countOverdueChecks()).thenReturn(2L);
        when(medicalService.countChecksDueSoon()).thenReturn(0L);
        when(medicalService.countDependantRequests()).thenReturn(1L);

        assertThat(service.actionsFor(user, Set.of("MEDICAL_MANAGE"))).extracting(PendingAction::title)
                .containsExactlyInAnyOrder("Fitness-for-duty checks overdue", "Health-insurance dependant changes to approve");
        assertThat(service.actionsFor(user, Set.of("ROLE_HR_ADMIN"))).extracting(PendingAction::title)
                .containsExactly("Health-insurance dependant changes to approve");
        assertThat(service.actionsFor(user, Set.of("STAFF_READ"))).isEmpty();
    }

    @Test
    void hrWithAwardManage_seesMilestonesWithoutAnAward() {
        when(longService.countDueWithoutAward()).thenReturn(3L);
        assertThat(service.actionsFor(user, Set.of("AWARD_MANAGE"))).singleElement().satisfies(a -> {
            assertThat(a.title()).isEqualTo("Service milestones reached without an award");
            assertThat(a.count()).isEqualTo(3);
        });
    }

    @Test
    void aFailingSource_isSkipped_andTheRestStillShow() {
        when(cases.findByStaffProfileOrderByCreatedAtDesc(profile)).thenThrow(new IllegalStateException("boom"));
        when(leave.pending(user)).thenReturn(List.of(mock(LeaveRequestResponse.class)));

        assertThat(service.actionsFor(user, Set.of())).extracting(PendingAction::title).containsExactly("Leave requests to review");
    }

    @Test
    void userWithoutAStaffProfile_stillSeesReviewQueues() {
        when(staffProfiles.findByUser(user)).thenReturn(Optional.empty());
        when(leave.pending(user)).thenReturn(List.of(mock(LeaveRequestResponse.class)));

        assertThat(service.actionsFor(user, Set.of())).extracting(PendingAction::title).containsExactly("Leave requests to review");
        verifyNoInteractions(cases, documents);
    }

    @Test
    void committeeActionItemsAreListedForTheirOwner_andTermsEndingForCommitteeManagers() {
        var action = new com.uniservice.committees.dto.CommitteeDtos.ActionView(1L, 2L, 3L, "Senate", "Regular meeting",
                null, "Draft the report", 10L, "Ada Obi", TODAY.minusDays(1),
                com.uniservice.committees.entity.ActionItemStatus.OPEN, null, null, true);
        when(committeeService.openActionsFor(user)).thenReturn(List.of(action));
        when(committeeService.countTermsEnding()).thenReturn(2L);

        List<PendingAction> staffView = service.actionsFor(user, Set.of());
        assertThat(staffView).extracting(PendingAction::title).containsExactly("Action: Draft the report");
        assertThat(staffView.get(0).overdue()).isTrue();
        assertThat(staffView.get(0).link()).isEqualTo("/my-committees");

        List<PendingAction> managerView = service.actionsFor(user, Set.of("COMMITTEE_MANAGE"));
        assertThat(managerView).extracting(PendingAction::title)
                .contains("Committee terms ending within 60 days");
    }

    @Test
    void openExitQuestionnaire_isListedForTheLeaver_andHrSeesWhoHasNotAnswered() {
        when(exitInterviewService.awaitingResponse(user)).thenReturn(List.of(new com.uniservice.exitinterviews.dto.ExitInterviewDtos.MyExitInterview(
                3L, com.uniservice.separation.entity.SeparationType.RESIGNATION, TODAY.plusDays(20),
                com.uniservice.exitinterviews.entity.ExitInterviewStatus.INVITED, true, null, null, null)));

        assertThat(service.actionsFor(user, Set.of())).extracting(PendingAction::title)
                .containsExactly("Answer your exit questionnaire");

        when(exitInterviewService.countAwaitingResponse()).thenReturn(2L);
        assertThat(service.actionsFor(user, Set.of("EXIT_INTERVIEW_VIEW"))).extracting(PendingAction::title)
                .contains("Leavers who have not answered the exit questionnaire");
    }
}
