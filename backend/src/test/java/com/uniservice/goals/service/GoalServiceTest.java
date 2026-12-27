package com.uniservice.goals.service;

import com.uniservice.appraisal.entity.AppraisalCycle;
import com.uniservice.appraisal.entity.AppraisalCycleStatus;
import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.entity.AppraisalStatus;
import com.uniservice.appraisal.repository.AppraisalCycleRepository;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.goals.dto.GoalDtos.*;
import com.uniservice.goals.entity.Goal;
import com.uniservice.goals.entity.GoalPlan;
import com.uniservice.goals.entity.GoalPlanStatus;
import com.uniservice.goals.entity.GoalUpdate;
import com.uniservice.goals.repository.GoalPlanRepository;
import com.uniservice.goals.repository.GoalUpdateRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GoalServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 8, 3);

    @Mock private GoalPlanRepository plans;
    @Mock private GoalUpdateRepository updates;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private AppraisalService appraisals;
    @Mock private AppraisalFormRepository appraisalForms;
    @Mock private AppraisalCycleRepository appraisalCycles;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private GoalService service;
    private User adaUser, head, stranger;
    private StaffProfile ada;
    private final AtomicLong ids = new AtomicLong(500);

    @BeforeEach
    void setUp() {
        service = new GoalService(plans, updates, staffProfiles, appraisals, appraisalForms, appraisalCycles, storage, notifications,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "Ada", "Obi");
        head = user(6L, "Bayo", "Ade");
        stranger = user(11L, "Tunde", "Lawal");
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").build();
        ada.setId(10L);
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(appraisals.resolveSupervisor(ada)).thenReturn(head);
        lenient().when(plans.save(any())).thenAnswer(inv -> {
            GoalPlan p = inv.getArgument(0);
            if (p.getId() == null) p.setId(40L);
            p.getGoals().forEach(g -> { if (g.getId() == null) g.setId(ids.incrementAndGet()); });
            return p;
        });
        lenient().when(updates.findByGoalInOrderByCreatedAtAscIdAsc(any())).thenReturn(List.of());
    }

    // ---- drafting and weights ----

    @Test
    void submittingNeedsThreeToEightGoalsWhoseWeightsAddUpToOneHundred() {
        GoalPlan plan = plan(GoalPlanStatus.DRAFT);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));

        service.saveDraft(40L, new PlanInput(List.of(input("A", 50), input("B", 50))), adaUser);
        assertThatThrownBy(() -> service.submit(40L, adaUser)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("between 3 and 8");

        service.saveDraft(40L, new PlanInput(List.of(input("A", 40), input("B", 30), input("C", 20))), adaUser);
        assertThatThrownBy(() -> service.submit(40L, adaUser)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("add up to 90%");

        service.saveDraft(40L, new PlanInput(List.of(input("A", 40), input("B", 30), input("C", 30))), adaUser);
        PlanResponse submitted = service.submit(40L, adaUser);

        assertThat(submitted.status()).isEqualTo(GoalPlanStatus.SUBMITTED);
        assertThat(submitted.totalWeight()).isEqualTo(100);
        assertThat(submitted.supervisorName()).isEqualTo("Bayo Ade");
        verify(notifications).notify(eq(head), contains("Ada Obi has submitted 2026 goals"), eq("/goals/team"));
    }

    @Test
    void draftsAreCappedAtEightGoalsAndEachWeightMustBeSensible() {
        GoalPlan plan = plan(GoalPlanStatus.DRAFT);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));
        List<GoalInput> nine = java.util.stream.IntStream.range(0, 9).mapToObj(i -> input("G" + i, 10)).toList();

        assertThatThrownBy(() -> service.saveDraft(40L, new PlanInput(nine), adaUser)).hasMessageContaining("at most 8");
        assertThatThrownBy(() -> service.saveDraft(40L, new PlanInput(List.of(input("A", 0))), adaUser)).hasMessageContaining("between 1 and 100");
        assertThatThrownBy(() -> service.saveDraft(40L, new PlanInput(List.of(input("A", 50))), stranger)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void submittedGoalsCannotBeEditedAndNeedASupervisorOnRecord() {
        GoalPlan plan = plan(GoalPlanStatus.SUBMITTED);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));
        assertThatThrownBy(() -> service.saveDraft(40L, new PlanInput(List.of()), adaUser)).hasMessageContaining("can no longer be changed");

        GoalPlan draft = withGoals(plan(GoalPlanStatus.DRAFT), 40, 30, 30);
        when(plans.findById(41L)).thenReturn(Optional.of(draft));
        when(appraisals.resolveSupervisor(ada)).thenReturn(null);
        assertThatThrownBy(() -> service.submit(41L, adaUser)).hasMessageContaining("No supervisor");
    }

    // ---- agree / send back ----

    @Test
    void theSupervisorAgreesTheGoals() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));

        PlanResponse r = service.decide(40L, new Decision(true, "Good set"), head);

        assertThat(r.status()).isEqualTo(GoalPlanStatus.AGREED);
        assertThat(plan.getAgreedAt()).isNotNull();
        assertThat(r.viewerIsSupervisor()).isTrue();
        verify(notifications).notify(eq(adaUser), contains("agreed"), eq("/my-goals"));
    }

    @Test
    void sendingBackNeedsACommentAndLetsTheStaffMemberEditAndResubmit() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.decide(40L, new Decision(false, " "), head)).hasMessageContaining("Say what should change");

        PlanResponse back = service.decide(40L, new Decision(false, "Make goal 2 measurable"), head);
        assertThat(back.status()).isEqualTo(GoalPlanStatus.RETURNED);
        assertThat(back.supervisorComment()).isEqualTo("Make goal 2 measurable");
        verify(notifications).notify(eq(adaUser), contains("Make goal 2 measurable"), eq("/my-goals"));

        service.saveDraft(40L, new PlanInput(List.of(input("A", 34), input("B", 33), input("C", 33))), adaUser);
        assertThat(service.submit(40L, adaUser).status()).isEqualTo(GoalPlanStatus.SUBMITTED);
    }

    @Test
    void onlyTheSupervisorCanAgreeCommentScoreOrCarry() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> service.decide(40L, new Decision(true, null), adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.decide(40L, new Decision(true, null), stranger)).isInstanceOf(AccessDeniedException.class);

        plan.setStatus(GoalPlanStatus.AGREED);
        Long goalId = plan.getGoals().get(0).getId();
        assertThatThrownBy(() -> service.comment(40L, goalId, "Hi", stranger)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.score(40L, new ScoreInput(List.of()), adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.carryIntoAppraisal(40L, adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.get(40L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- during the year ----

    @Test
    void progressIsRecordedOnAgreedGoalsWithOptionalEvidence() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));
        Long goalId = plan.getGoals().get(0).getId();
        MockMultipartFile file = new MockMultipartFile("file", "report.pdf", "application/pdf", new byte[]{1});
        StoredDocument doc = new StoredDocument();
        when(storage.store(file, adaUser)).thenReturn(doc);

        assertThatThrownBy(() -> service.recordProgress(40L, goalId, 10, "Started", null, adaUser)).hasMessageContaining("not been agreed");

        plan.setStatus(GoalPlanStatus.AGREED);
        assertThatThrownBy(() -> service.recordProgress(40L, goalId, 120, "Done", null, adaUser)).hasMessageContaining("between 0 and 100");
        service.recordProgress(40L, goalId, 60, "Half the modules written", file, adaUser);

        assertThat(plan.getGoals().get(0).getProgressPercent()).isEqualTo(60);
        ArgumentCaptor<GoalUpdate> saved = ArgumentCaptor.forClass(GoalUpdate.class);
        verify(updates).save(saved.capture());
        assertThat(saved.getValue().getDocument()).isSameAs(doc);
        assertThat(saved.getValue().isBySupervisor()).isFalse();
        assertThat(saved.getValue().getPercent()).isEqualTo(60);
    }

    @Test
    void bothSidesRecordTheMidYearCheckIn() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        plan.setStatus(GoalPlanStatus.AGREED);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));

        service.midYear(40L, "On track", adaUser);
        service.midYear(40L, "Agreed, keep going", head);

        assertThat(plan.getMidYearStaffNote()).isEqualTo("On track");
        assertThat(plan.getMidYearSupervisorNote()).isEqualTo("Agreed, keep going");
        assertThatThrownBy(() -> service.midYear(40L, "x", stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- year end and the appraisal ----

    @Test
    void theGoalScoreIsTheWeightedAverageOfTheSupervisorsRatings() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        plan.setStatus(GoalPlanStatus.AGREED);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));
        List<Goal> g = plan.getGoals();

        assertThatThrownBy(() -> service.score(40L, new ScoreInput(List.of(new GoalRating(g.get(0).getId(), 5))), head))
                .hasMessageContaining("Rate every goal");

        PlanResponse r = service.score(40L, new ScoreInput(List.of(
                new GoalRating(g.get(0).getId(), 5), new GoalRating(g.get(1).getId(), 3), new GoalRating(g.get(2).getId(), 2))), head);

        // (50*5 + 30*3 + 20*2) / 100 = 3.80
        assertThat(r.finalScore()).isEqualByComparingTo("3.80");
    }

    @Test
    void theScoreIsCarriedIntoThatYearsAppraisalUntilItIsCompleted() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 50, 0);
        plan.setStatus(GoalPlanStatus.AGREED);
        when(plans.findById(40L)).thenReturn(Optional.of(plan));
        assertThatThrownBy(() -> service.carryIntoAppraisal(40L, head)).hasMessageContaining("Rate the goals");

        plan.setFinalScore(new BigDecimal("4.25"));
        AppraisalForm lastYear = form(2025, AppraisalStatus.COMPLETED);
        AppraisalForm thisYear = form(2026, AppraisalStatus.AWAITING_UNIT_HEAD);
        when(appraisalForms.findByStaffProfileOrderByCreatedAtDesc(ada)).thenReturn(List.of(thisYear, lastYear));

        service.carryIntoAppraisal(40L, head);

        assertThat(thisYear.getGoalScore()).isEqualByComparingTo("4.25");
        assertThat(lastYear.getGoalScore()).isNull();
        assertThat(plan.getCarriedToAppraisalAt()).isNotNull();
        verify(appraisalForms).save(thisYear);

        thisYear.setStatus(AppraisalStatus.COMPLETED);
        assertThatThrownBy(() -> service.carryIntoAppraisal(40L, head)).hasMessageContaining("already been completed");
    }

    @Test
    void theAppraisalFormShowsTheAgreedGoalsToAnyoneWhoMayOpenIt() {
        GoalPlan plan = withGoals(submittedTo(head), 50, 30, 20);
        plan.setStatus(GoalPlanStatus.AGREED);
        plan.getGoals().get(0).setProgressPercent(80);
        AppraisalForm f = form(2026, AppraisalStatus.AWAITING_UNIT_HEAD);
        f.setGoalScore(new BigDecimal("3.50"));
        when(appraisalForms.findById(90L)).thenReturn(Optional.of(f));
        when(plans.findByStaffProfileAndYear(ada, 2026)).thenReturn(Optional.of(plan));

        AppraisalGoals g = service.forAppraisal(90L, head);

        verify(appraisals).getById(90L, head);
        assertThat(g.plan().goals()).hasSize(3);
        assertThat(g.plan().goals().get(0).progressPercent()).isEqualTo(80);
        assertThat(g.appraisalGoalScore()).isEqualByComparingTo("3.50");

        // Goals that were never agreed are not shown.
        plan.setStatus(GoalPlanStatus.SUBMITTED);
        assertThat(service.forAppraisal(90L, head).plan()).isNull();

        // The appraisal's own access rules apply.
        when(appraisals.getById(90L, stranger)).thenThrow(new AccessDeniedException("no"));
        assertThatThrownBy(() -> service.forAppraisal(90L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- waiting for you ----

    @Test
    void waitingForYouListsGoalsToSetAgreeAndCheckIn() {
        AppraisalCycle cycle = AppraisalCycle.builder().year(2026).status(AppraisalCycleStatus.OPEN).build();
        when(appraisalCycles.findByYear(2026)).thenReturn(Optional.of(cycle));
        when(plans.findByStaffProfileAndYear(ada, 2026)).thenReturn(Optional.empty());
        assertThat(service.pendingActions(adaUser)).extracting(PendingAction::title).contains("Set your 2026 goals");

        GoalPlan agreed = withGoals(submittedTo(head), 50, 30, 20);
        agreed.setStatus(GoalPlanStatus.AGREED);
        when(plans.findByStaffProfileAndYear(ada, 2026)).thenReturn(Optional.of(agreed));
        assertThat(service.pendingActions(adaUser)).extracting(PendingAction::title).contains("Record your mid-year goals check-in");

        GoalPlan waiting = withGoals(submittedTo(head), 50, 30, 20);
        when(plans.findBySupervisorAndStatusInOrderByYearDescIdAsc(eq(head), any())).thenReturn(List.of(waiting, agreed));
        assertThat(service.pendingActions(head)).extracting(PendingAction::title)
                .containsExactly("Goals to agree with your staff", "Mid-year goals check-ins to record");
    }

    // ---- helpers ----

    private GoalPlan plan(GoalPlanStatus status) {
        GoalPlan p = GoalPlan.builder().staffProfile(ada).year(2026).status(status).build();
        p.setId(40L);
        return p;
    }

    private GoalPlan submittedTo(User supervisor) {
        GoalPlan p = plan(GoalPlanStatus.SUBMITTED);
        p.setSupervisor(supervisor);
        return p;
    }

    private GoalPlan withGoals(GoalPlan p, int... weights) {
        for (int i = 0; i < weights.length; i++) {
            Goal g = Goal.builder().plan(p).sortOrder(i).title("Goal " + (i + 1)).measure("Measure").weight(weights[i])
                    .dueDate(LocalDate.of(2026, 12, 1)).build();
            g.setId(ids.incrementAndGet());
            p.getGoals().add(g);
        }
        return p;
    }

    private AppraisalForm form(int year, AppraisalStatus status) {
        AppraisalCycle c = AppraisalCycle.builder().year(year).build();
        AppraisalForm f = AppraisalForm.builder().cycle(c).staffProfile(ada).status(status).build();
        f.setId(90L);
        return f;
    }

    private static GoalInput input(String title, int weight) {
        return new GoalInput(title, null, "Delivered on time", weight, LocalDate.of(2026, 11, 30));
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        return u;
    }
}
