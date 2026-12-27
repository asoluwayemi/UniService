package com.uniservice.feedback360.service;

import com.uniservice.appraisal.entity.AppraisalCycle;
import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.appraisal.repository.AppraisalFormRepository;
import com.uniservice.appraisal.service.AppraisalService;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.feedback360.dto.FeedbackDtos.*;
import com.uniservice.feedback360.entity.*;
import com.uniservice.feedback360.repository.FeedbackParticipantRepository;
import com.uniservice.feedback360.repository.FeedbackRaterRepository;
import com.uniservice.feedback360.repository.FeedbackResponseRepository;
import com.uniservice.feedback360.repository.FeedbackRoundRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeedbackServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 5);

    @Mock private FeedbackRoundRepository rounds;
    @Mock private FeedbackParticipantRepository participants;
    @Mock private FeedbackRaterRepository raters;
    @Mock private FeedbackResponseRepository responses;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private AppraisalService appraisals;
    @Mock private AppraisalFormRepository appraisalForms;
    @Mock private NotificationService notifications;

    private FeedbackService service;
    private User adaUser, head, stranger;
    private final List<User> colleagues = new ArrayList<>();
    private StaffProfile ada;
    private FeedbackRound round;
    private final AtomicLong ids = new AtomicLong(1000);
    private final List<FeedbackResponse> saved = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new FeedbackService(rounds, participants, raters, responses, staffProfiles, users, appraisals, appraisalForms,
                notifications, Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "Ada", "Obi");
        head = user(6L, "Bayo", "Ade");
        stranger = user(11L, "Tunde", "Lawal");
        for (long i = 0; i < 10; i++) {
            User c = user(20L + i, "Colleague" + i, "Staff");
            colleagues.add(c);
            lenient().when(users.findById(c.getId())).thenReturn(Optional.of(c));
        }
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").build();
        ada.setId(10L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(appraisals.resolveSupervisor(ada)).thenReturn(head);
        lenient().when(rounds.save(any())).thenAnswer(inv -> {
            FeedbackRound r = inv.getArgument(0);
            if (r.getId() == null) r.setId(1L);
            r.getQuestions().forEach(q -> { if (q.getId() == null) q.setId(ids.incrementAndGet()); });
            return r;
        });
        lenient().when(participants.save(any())).thenAnswer(inv -> {
            FeedbackParticipant p = inv.getArgument(0);
            if (p.getId() == null) p.setId(50L);
            p.getRaters().forEach(r -> { if (r.getId() == null) r.setId(ids.incrementAndGet()); });
            return p;
        });
        lenient().when(responses.save(any())).thenAnswer(inv -> {
            saved.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        lenient().when(responses.findByParticipant(any())).thenAnswer(inv -> List.copyOf(saved));
        service.createRound(new RoundInput("2026 feedback", TODAY.minusDays(1), TODAY.plusDays(20), List.of(10L), null));
        round = capturedRound();
    }

    // ---- HR opens a round ----

    @Test
    void aRoundUsesTheDefaultQuestionsAndIncludesASelfRatingForEachPerson() {
        assertThat(round.getQuestions()).extracting(FeedbackQuestion::getText).hasSize(5)
                .anyMatch(t -> t.startsWith("Teamwork")).anyMatch(t -> t.startsWith("Service"));
        FeedbackParticipant p = participant();
        assertThat(p.getSupervisor()).isEqualTo(head);
        assertThat(p.getStatus()).isEqualTo(ParticipantStatus.NOMINATING);
        assertThat(p.getRaters()).singleElement().satisfies(r -> {
            assertThat(r.getRelationship()).isEqualTo(RaterRelationship.SELF);
            assertThat(r.getRater()).isEqualTo(adaUser);
        });
        verify(notifications).notify(eq(adaUser), contains("Nominate"), eq("/my-feedback"));

        assertThatThrownBy(() -> service.createRound(new RoundInput("x", TODAY, TODAY.minusDays(1), List.of(10L), null)))
                .hasMessageContaining("cannot close before it opens");
    }

    // ---- nominations ----

    @Test
    void theSubjectNominatesThreeToEightColleagues() {
        FeedbackParticipant p = participant();
        when(participants.findById(50L)).thenReturn(Optional.of(p));

        service.saveNominations(50L, nominations(2), adaUser);
        assertThatThrownBy(() -> service.submitNominations(50L, adaUser)).hasMessageContaining("between 3 and 8");
        assertThatThrownBy(() -> service.saveNominations(50L, nominations(9), adaUser)).hasMessageContaining("at most 8");
        assertThatThrownBy(() -> service.saveNominations(50L,
                new NominationsInput(List.of(new NomineeInput(adaUser.getId(), RaterRelationship.PEER))), adaUser))
                .hasMessageContaining("self-rating is added automatically");
        assertThatThrownBy(() -> service.saveNominations(50L, nominations(3), stranger)).isInstanceOf(AccessDeniedException.class);

        service.saveNominations(50L, nominations(4), adaUser);
        ParticipantResponse r = service.submitNominations(50L, adaUser);

        assertThat(r.status()).isEqualTo(ParticipantStatus.AWAITING_APPROVAL);
        assertThat(r.raters()).hasSize(4);
        verify(notifications).notify(eq(head), contains("approve the list"), eq("/feedback-360/approvals"));
    }

    @Test
    void onlyTheSupervisorApprovesTheListAndMayAddRaters() {
        FeedbackParticipant p = submitted(3);

        assertThatThrownBy(() -> service.decide(50L, new ApprovalInput(true, null, null), adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.decide(50L, new ApprovalInput(true, null, null), stranger)).isInstanceOf(AccessDeniedException.class);
        assertThat(p.getStatus()).isEqualTo(ParticipantStatus.AWAITING_APPROVAL);

        ParticipantResponse r = service.decide(50L, new ApprovalInput(true, "Added your project lead",
                List.of(new NomineeInput(colleagues.get(9).getId(), RaterRelationship.OTHER))), head);

        assertThat(r.status()).isEqualTo(ParticipantStatus.APPROVED);
        assertThat(r.raters()).hasSize(4).filteredOn(NomineeResponse::addedBySupervisor).singleElement()
                .extracting(NomineeResponse::userId).isEqualTo(colleagues.get(9).getId());
        colleagues.subList(0, 3).forEach(c -> verify(notifications).notify(eq(c), contains("anonymous"), eq("/my-feedback")));
        verify(notifications).notify(eq(colleagues.get(9)), contains("Ada Obi"), eq("/my-feedback"));
    }

    @Test
    void theSupervisorCanSendTheListBackWithAComment() {
        FeedbackParticipant p = submitted(3);
        assertThatThrownBy(() -> service.decide(50L, new ApprovalInput(false, "", null), head)).hasMessageContaining("Say what should change");

        service.decide(50L, new ApprovalInput(false, "Add someone from your committee", null), head);

        assertThat(p.getStatus()).isEqualTo(ParticipantStatus.NOMINATING);
        verify(notifications).notify(eq(adaUser), contains("Add someone from your committee"), eq("/my-feedback"));
    }

    @Test
    void raterCannotAnswerBeforeTheListIsApprovedButTheSelfRatingCan() {
        FeedbackParticipant p = submitted(3);
        FeedbackRater peer = rater(p, colleagues.get(0));
        when(raters.findById(peer.getId())).thenReturn(Optional.of(peer));
        assertThatThrownBy(() -> service.answer(peer.getId(), allFives(), colleagues.get(0))).hasMessageContaining("not been approved");

        FeedbackRater self = rater(p, adaUser);
        when(raters.findById(self.getId())).thenReturn(Optional.of(self));
        service.answer(self.getId(), allFives(), adaUser);
        assertThat(saved).singleElement().satisfies(r -> assertThat(r.isSelfRating()).isTrue());
        assertThatThrownBy(() -> service.answer(self.getId(), allFives(), adaUser)).hasMessageContaining("already answered");
        assertThatThrownBy(() -> service.answer(peer.getId(), allFives(), stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- anonymity ----

    @Test
    void resultsStayHiddenUntilThreeRatersHaveAnswered() {
        FeedbackParticipant p = approved(4);
        when(participants.findById(50L)).thenReturn(Optional.of(p));
        answerAs(p, adaUser, 4, "I think I listen well");
        answerAs(p, colleagues.get(0), 5, "Always helpful");
        answerAs(p, colleagues.get(1), 3, "Could reply faster");

        Report early = service.report(50L, adaUser, false);
        assertThat(early.answered()).isEqualTo(2);
        assertThat(early.shown()).isFalse();
        assertThat(early.overallAverage()).isNull();
        assertThat(early.questions()).allSatisfy(q -> {
            assertThat(q.average()).isNull();
            assertThat(q.comments()).isEmpty();
            assertThat(q.selfScore()).isEqualTo(4); // self-rating is shown alongside
        });

        answerAs(p, colleagues.get(2), 1, "Misses deadlines");
        Report ready = service.report(50L, head, false);

        assertThat(ready.shown()).isTrue();
        assertThat(ready.answered()).isEqualTo(3);
        assertThat(ready.invited()).isEqualTo(4);
        assertThat(ready.overallAverage()).isEqualTo(3.0);
        assertThat(ready.selfAverage()).isEqualTo(4.0);
        QuestionResult first = ready.questions().get(0);
        assertThat(first.average()).isEqualTo(3.0);
        assertThat(first.comments()).containsExactlyInAnyOrder("Always helpful", "Could reply faster", "Misses deadlines");
        assertThat(first.selfComment()).isEqualTo("I think I listen well");
        // Nothing in the report names a rater.
        assertThat(ready.toString()).doesNotContain("Colleague");

        assertThatThrownBy(() -> service.report(50L, stranger, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void commentsAreShuffled() {
        FeedbackParticipant p = approved(8);
        when(participants.findById(50L)).thenReturn(Optional.of(p));
        for (int i = 0; i < 8; i++) answerAs(p, colleagues.get(i), 3, "Comment " + i);

        Set<List<String>> orders = new HashSet<>();
        for (int i = 0; i < 20; i++) orders.add(service.report(50L, adaUser, false).questions().get(0).comments());

        assertThat(orders.size()).isGreaterThan(1);
    }

    @Test
    void hrSeesWhoHasAnsweredButNotWhoSaidWhat() throws Exception {
        FeedbackParticipant p = approved(3);
        when(rounds.findById(1L)).thenReturn(Optional.of(round));
        when(participants.findByRoundOrderByIdAsc(round)).thenReturn(List.of(p));
        answerAs(p, colleagues.get(0), 5, "Brilliant");
        answerAs(p, colleagues.get(1), 2, "Hard to reach");

        RoundDetail detail = service.round(1L);
        ParticipantProgress progress = detail.participants().get(0);
        assertThat(progress.answered()).isEqualTo(2);
        assertThat(progress.raters()).extracting(RaterStatus::name, RaterStatus::answered).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Colleague0 Staff", true),
                org.assertj.core.groups.Tuple.tuple("Colleague1 Staff", true),
                org.assertj.core.groups.Tuple.tuple("Colleague2 Staff", false));
        // The progress view carries no scores or comments.
        assertThat(Arrays.stream(RaterStatus.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("name", "relationship", "answered");
        assertThat(detail.toString()).doesNotContain("Brilliant").doesNotContain("Hard to reach");

        // What was said is stored with no link to who said it, and without timestamps to match against.
        for (Class<?> type : List.of(FeedbackResponse.class, FeedbackAnswer.class)) {
            for (Field f : type.getDeclaredFields()) {
                assertThat(f.getType()).as(type.getSimpleName() + "." + f.getName()).isNotEqualTo(User.class).isNotEqualTo(FeedbackRater.class);
            }
        }
        assertThat(saved).allSatisfy(r -> {
            assertThat(r.getCreatedAt()).isNull();
            assertThat(r.getCreatedBy()).isNull();
            r.getAnswers().forEach(a -> assertThat(a.getCreatedAt()).isNull());
        });

        // HR's own report is the same anonymised summary, held back below the threshold.
        when(participants.findById(50L)).thenReturn(Optional.of(p));
        Report hr = service.report(50L, stranger, true);
        assertThat(hr.shown()).isFalse();
        assertThat(hr.questions()).allSatisfy(q -> assertThat(q.comments()).isEmpty());
    }

    // ---- the appraisal ----

    @Test
    void theReportCanBeAttachedToTheSubjectsAppraisal() {
        FeedbackParticipant p = approved(3);
        when(participants.findById(50L)).thenReturn(Optional.of(p));
        AppraisalForm lastYear = AppraisalForm.builder().staffProfile(ada).cycle(AppraisalCycle.builder().year(2025).build()).build();
        lastYear.setId(89L);
        AppraisalForm thisYear = AppraisalForm.builder().staffProfile(ada).cycle(AppraisalCycle.builder().year(2026).build()).build();
        thisYear.setId(90L);
        when(appraisalForms.findByStaffProfileOrderByCreatedAtDesc(ada)).thenReturn(List.of(thisYear, lastYear));

        assertThatThrownBy(() -> service.attachToAppraisal(50L, 2027, adaUser)).hasMessageContaining("no 2027 appraisal form for Ada Obi");
        assertThatThrownBy(() -> service.attachToAppraisal(50L, 2026, stranger)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.attachToAppraisal(50L, 2025, adaUser).appraisalFormId()).isEqualTo(89L);
        assertThat(service.attachToAppraisal(50L, 2026, head).appraisalFormId()).isEqualTo(90L);

        when(participants.findByAppraisalForm_Id(90L)).thenReturn(List.of(p));
        List<Report> attached = service.forAppraisal(90L, head);
        verify(appraisals).getById(90L, head);
        assertThat(attached).singleElement().extracting(Report::participantId).isEqualTo(50L);

        when(appraisals.getById(90L, stranger)).thenThrow(new AccessDeniedException("no"));
        assertThatThrownBy(() -> service.forAppraisal(90L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- waiting for you ----

    @Test
    void waitingForYouAsksRatersSubjectsAndSupervisors() {
        FeedbackParticipant p = approved(3);
        FeedbackRater peer = p.getRaters().stream().filter(r -> r.getRater().equals(colleagues.get(0))).findFirst().orElseThrow();
        lenient().when(raters.findByRaterAndAnsweredAtIsNull(colleagues.get(0))).thenReturn(List.of(peer));
        assertThat(service.pendingActions(colleagues.get(0))).extracting(PendingAction::title).containsExactly("Give 360 feedback for Ada Obi");

        p.setStatus(ParticipantStatus.NOMINATING);
        when(participants.findBySubjectOrderByIdDesc(ada)).thenReturn(List.of(p));
        assertThat(service.pendingActions(adaUser)).extracting(PendingAction::title).contains("Nominate raters for 2026 feedback");

        p.setStatus(ParticipantStatus.AWAITING_APPROVAL);
        when(participants.findBySupervisorAndStatusInOrderByIdDesc(eq(head), any())).thenReturn(List.of(p));
        assertThat(service.pendingActions(head)).extracting(PendingAction::title).containsExactly("360 feedback rater lists to approve");
    }

    // ---- helpers ----

    private FeedbackRound capturedRound() {
        ArgumentCaptor<FeedbackRound> c = ArgumentCaptor.forClass(FeedbackRound.class);
        verify(rounds).save(c.capture());
        return c.getValue();
    }

    private FeedbackParticipant participant() {
        ArgumentCaptor<FeedbackParticipant> c = ArgumentCaptor.forClass(FeedbackParticipant.class);
        verify(participants, atLeastOnce()).save(c.capture());
        return c.getAllValues().get(0);
    }

    private FeedbackParticipant submitted(int nominees) {
        FeedbackParticipant p = participant();
        lenient().when(participants.findById(50L)).thenReturn(Optional.of(p));
        service.saveNominations(50L, nominations(nominees), adaUser);
        service.submitNominations(50L, adaUser);
        return p;
    }

    private FeedbackParticipant approved(int nominees) {
        FeedbackParticipant p = submitted(nominees);
        service.decide(50L, new ApprovalInput(true, null, null), head);
        return p;
    }

    private FeedbackRater rater(FeedbackParticipant p, User u) {
        return p.getRaters().stream().filter(r -> r.getRater().equals(u)).findFirst().orElseThrow();
    }

    private void answerAs(FeedbackParticipant p, User u, int score, String comment) {
        FeedbackRater r = rater(p, u);
        when(raters.findById(r.getId())).thenReturn(Optional.of(r));
        service.answer(r.getId(), new AnswersInput(round.getQuestions().stream()
                .map(q -> new AnswerInput(q.getId(), score, comment)).toList()), u);
    }

    private AnswersInput allFives() {
        return new AnswersInput(round.getQuestions().stream().map(q -> new AnswerInput(q.getId(), 5, null)).toList());
    }

    private NominationsInput nominations(int n) {
        return new NominationsInput(colleagues.subList(0, n).stream()
                .map(c -> new NomineeInput(c.getId(), RaterRelationship.PEER)).toList());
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
