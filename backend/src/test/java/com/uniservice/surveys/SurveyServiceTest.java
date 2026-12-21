package com.uniservice.surveys;

import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.surveys.dto.SurveyDtos.*;
import com.uniservice.surveys.entity.*;
import com.uniservice.surveys.repository.SurveyAnswerRepository;
import com.uniservice.surveys.repository.SurveyParticipationRepository;
import com.uniservice.surveys.repository.SurveyRepository;
import com.uniservice.surveys.repository.SurveyResponseRepository;
import com.uniservice.surveys.service.SurveyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SurveyServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);

    @Mock private SurveyRepository surveys;
    @Mock private SurveyParticipationRepository participations;
    @Mock private SurveyResponseRepository responses;
    @Mock private SurveyAnswerRepository answers;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private NotificationService notifications;

    private SurveyService service;
    private OrgUnit science;
    private OrgUnit physics;
    private OrgUnit bursary;
    private User ada;      // academic, Physics (inside Science)
    private User bayo;     // non-academic, Bursary
    private User hr;
    private StaffProfile adaProfile;
    private StaffProfile bayoProfile;

    @BeforeEach
    void setUp() {
        service = new SurveyService(surveys, participations, responses, answers, orgUnits, staffProfiles, notifications,
                Clock.fixed(NOW, ZoneOffset.UTC));
        science = unit(1L, "Faculty of Science", null);
        physics = unit(2L, "Department of Physics", science);
        bursary = unit(3L, "Bursary", null);
        ada = user(5L, "Ada", "Obi");
        bayo = user(6L, "Bayo", "Ade");
        hr = user(9L, "Hauwa", "Bello");
        adaProfile = profile(10L, ada, "UI/1", StaffCategory.ACADEMIC, physics);
        bayoProfile = profile(11L, bayo, "UI/2", StaffCategory.NON_ACADEMIC, bursary);
        lenient().when(staffProfiles.findByUser(ada)).thenReturn(Optional.of(adaProfile));
        lenient().when(staffProfiles.findByUser(bayo)).thenReturn(Optional.of(bayoProfile));
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED))
                .thenReturn(List.of(adaProfile, bayoProfile));
        lenient().when(surveys.save(any())).thenAnswer(inv -> {
            Survey s = inv.getArgument(0);
            if (s.getId() == null) s.setId(99L);
            return s;
        });
    }

    // ---- writing and publishing ----

    @Test
    void publishingNotifiesOnlyTheChosenUnitIncludingItsSubUnits() {
        when(orgUnits.findAllById(List.of(1L))).thenReturn(List.of(science));

        ManagedSurvey saved = service.create(request(SurveyKind.SURVEY, List.of(1L), null, true, true,
                List.of(rating("How is the canteen?", true))), hr);

        assertThat(saved.status()).isEqualTo(SurveyStatus.PUBLISHED);
        assertThat(saved.publishedBy()).isEqualTo("Hauwa Bello");
        assertThat(saved.audienceLabel()).isEqualTo("All staff in Faculty of Science");
        assertThat(saved.open()).isTrue();
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(notifications).notify(eq(ada), message.capture(), eq("/surveys"));
        verify(notifications, never()).notify(eq(bayo), anyString(), anyString());
        assertThat(message.getValue()).isEqualTo("Please answer the survey: Staff welfare (closes 2026-12-31)");
    }

    @Test
    void savingADraftNotifiesNobody() {
        ManagedSurvey saved = service.create(request(SurveyKind.SURVEY, List.of(), null, false, false,
                List.of(rating("Q", false))), hr);

        assertThat(saved.status()).isEqualTo(SurveyStatus.DRAFT);
        assertThat(saved.questions()).hasSize(1);
        verifyNoInteractions(notifications);
    }

    @Test
    void rejectsAPollWithMoreThanOneQuestionAndChoiceQuestionsWithFewerThanTwoChoices() {
        assertThatThrownBy(() -> service.create(request(SurveyKind.POLL, List.of(), null, false, false,
                List.of(rating("A", true), rating("B", true))), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("exactly one question");
        assertThatThrownBy(() -> service.create(request(SurveyKind.SURVEY, List.of(), null, false, false,
                List.of(new QuestionRequest(QuestionType.SINGLE_CHOICE, "Pick", true, List.of("Only", " ")))), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least two choices");
    }

    @Test
    void rejectsACloseDateBeforeTheOpenDate() {
        SurveyRequest bad = new SurveyRequest("T", null, SurveyKind.SURVEY, null, List.of(), false,
                TODAY.plusDays(5), TODAY.plusDays(2), List.of(rating("Q", true)), false);
        assertThatThrownBy(() -> service.create(bad, hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyADraftCanBeChanged() {
        Survey s = survey(1L, false);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        assertThatThrownBy(() -> service.update(1L, request(SurveyKind.SURVEY, List.of(), null, false, false,
                List.of(rating("Q", true))), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- staff ----

    @Test
    void staffSeeOpenSurveysForThemUntilTheyAnswer() {
        Survey forAcademics = survey(1L, false);
        forAcademics.setAudienceCategory(StaffCategory.ACADEMIC);
        Survey notYetOpen = survey(2L, false);
        notYetOpen.setOpensOn(TODAY.plusDays(1));
        Survey ended = survey(3L, false);
        ended.setClosesOn(TODAY.minusDays(1));
        when(surveys.findByStatusOrderByClosesOnAsc(SurveyStatus.PUBLISHED)).thenReturn(List.of(forAcademics, notYetOpen, ended));

        assertThat(service.awaitingResponse(ada)).extracting(MySurvey::id).containsExactly(1L);
        assertThat(service.mine(bayo)).isEmpty();

        when(participations.findByUser(ada)).thenReturn(List.of(
                SurveyParticipation.builder().survey(forAcademics).user(ada).respondedAt(NOW).build()));
        assertThat(service.awaitingResponse(ada)).isEmpty();
        assertThat(service.mine(ada)).singleElement().satisfies(m -> assertThat(m.responded()).isTrue());
    }

    @Test
    void eachPersonAnswersOnlyOnce() {
        Survey s = survey(1L, true);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        when(participations.existsBySurveyAndUser(s, ada)).thenReturn(true);

        assertThatThrownBy(() -> service.respond(1L, fullAnswer(), ada))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already answered");
        verify(responses, never()).save(any());
    }

    @Test
    void someoneOutsideTheAudienceCannotAnswer() {
        Survey s = survey(1L, true);
        s.getUnits().add(bursary);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> service.respond(1L, fullAnswer(), ada)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void requiredQuestionsMustBeAnsweredAndAnswersMustBeValid() {
        Survey s = survey(1L, false);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));

        assertThatThrownBy(() -> service.respond(1L, new ResponseRequest(List.of()), ada))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Please answer");
        assertThatThrownBy(() -> service.respond(1L, new ResponseRequest(List.of(
                new AnswerRequest(11L, List.of(7), null, null),
                new AnswerRequest(13L, null, 6, null))), ada))
                .isInstanceOf(IllegalArgumentException.class);
        verify(participations, never()).save(any());
    }

    @Test
    void aNamedResponseRecordsTheRespondent() {
        Survey s = survey(1L, false);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));

        service.respond(1L, fullAnswer(), ada);

        ArgumentCaptor<SurveyResponse> saved = ArgumentCaptor.forClass(SurveyResponse.class);
        verify(responses).save(saved.capture());
        assertThat(saved.getValue().getUser()).isEqualTo(ada);
        assertThat(saved.getValue().getSubmittedAt()).isEqualTo(NOW);
        // Multiple choice gives a row per option ticked.
        assertThat(saved.getValue().getAnswers()).hasSize(6);
    }

    @Test
    void anAnonymousResponseCarriesNothingThatPointsToThePerson() {
        Survey s = survey(1L, true);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));

        MySurvey result = service.respond(1L, fullAnswer(), ada);

        assertThat(result.responded()).isTrue();
        ArgumentCaptor<SurveyResponse> saved = ArgumentCaptor.forClass(SurveyResponse.class);
        verify(responses).save(saved.capture());
        SurveyResponse r = saved.getValue();
        assertThat(r.getUser()).isNull();
        assertThat(r.getSubmittedAt()).isNull();
        assertThat(r.getCreatedAt()).isNull();
        assertThat(r.getUpdatedAt()).isNull();
        assertThat(r.getCreatedBy()).isNull();
        assertThat(r.getUpdatedBy()).isNull();
        assertThat(r.getAnswers()).isNotEmpty().allSatisfy(a -> {
            assertThat(a.getCreatedAt()).isNull();
            assertThat(a.getCreatedBy()).isNull();
        });
        // Only the separate participation knows that Ada took part.
        ArgumentCaptor<SurveyParticipation> took = ArgumentCaptor.forClass(SurveyParticipation.class);
        verify(participations).save(took.capture());
        assertThat(took.getValue().getUser()).isEqualTo(ada);
    }

    // ---- results ----

    @Test
    void anonymousResultsHideBreakdownsBelowFiveAnswersAndNeverNameAnyone() {
        Survey s = survey(1L, true);
        s.setStatus(SurveyStatus.CLOSED);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        List<StaffProfile> staff = new ArrayList<>();
        List<SurveyParticipation> took = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            User u = user(100L + i, "Person" + i, "Surname" + i);
            staff.add(profile(200L + i, u, "UI/9" + i, StaffCategory.ACADEMIC, physics));
            took.add(SurveyParticipation.builder().survey(s).user(u).respondedAt(NOW).build());
        }
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(staff);
        when(participations.findBySurvey(s)).thenReturn(took);
        List<SurveyAnswer> rows = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            SurveyResponse r = SurveyResponse.builder().survey(s).build();
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(2)).rating(4).build());
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(4)).textValue("Secret " + i).build());
        }
        when(answers.findByResponseSurvey(s)).thenReturn(rows);

        Results results = service.results(1L);

        assertThat(results.responseCount()).isEqualTo(4);
        assertThat(results.responseRate()).isEqualTo(100.0);
        assertThat(results.nonRespondents()).isNull();
        assertThat(results.questions()).allSatisfy(q -> {
            assertThat(q.hidden()).isTrue();
            assertThat(q.options()).isEmpty();
            assertThat(q.texts()).isEmpty();
            assertThat(q.average()).isNull();
        });
        String csv = new String(service.resultsCsv(1L), StandardCharsets.UTF_8);
        assertThat(csv).doesNotContain("Secret").doesNotContain("Person").doesNotContain("UI/9").contains("Hidden");
        verify(responses, never()).findBySurvey(any());
    }

    @Test
    void anonymousResultsWithEnoughAnswersGiveCountsAndSortedTextsOnly() {
        Survey s = survey(1L, true);
        s.setStatus(SurveyStatus.PUBLISHED);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        List<SurveyParticipation> took = new ArrayList<>();
        List<SurveyAnswer> rows = new ArrayList<>();
        String[] texts = {"zebra", "apple", "Mango", "kiwi", "banana"};
        for (int i = 0; i < 5; i++) {
            User u = user(100L + i, "Person" + i, "Surname" + i);
            took.add(SurveyParticipation.builder().survey(s).user(u).respondedAt(NOW).build());
            SurveyResponse r = SurveyResponse.builder().survey(s).build();
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(0)).choice(i < 3 ? 0 : 1).build());
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(1)).choice(0).build());
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(1)).choice(2).build());
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(2)).rating(i + 1).build());
            rows.add(SurveyAnswer.builder().response(r).question(s.getQuestions().get(4)).textValue(texts[i]).build());
        }
        when(participations.findBySurvey(s)).thenReturn(took);
        when(answers.findByResponseSurvey(s)).thenReturn(rows);

        Results results = service.results(1L);

        assertThat(results.audienceSize()).isEqualTo(2);
        assertThat(results.responseRate()).isEqualTo(100.0);
        QuestionResult single = results.questions().get(0);
        assertThat(single.hidden()).isFalse();
        assertThat(single.options()).extracting(OptionResult::count).containsExactly(3L, 2L, 0L);
        assertThat(single.options()).extracting(OptionResult::percent).containsExactly(60.0, 40.0, 0.0);
        QuestionResult multi = results.questions().get(1);
        assertThat(multi.answered()).isEqualTo(5);
        assertThat(multi.options()).extracting(OptionResult::percent).containsExactly(100.0, 0.0, 100.0);
        assertThat(results.questions().get(2).average()).isEqualTo(3.0);
        QuestionResult yesNo = results.questions().get(3);
        assertThat(yesNo.answered()).isZero();
        assertThat(yesNo.hidden()).isTrue();
        assertThat(results.questions().get(4).texts()).containsExactly("apple", "banana", "kiwi", "Mango", "zebra");

        String csv = new String(service.resultsCsv(1L), StandardCharsets.UTF_8);
        assertThat(csv).contains("\"apple\"").doesNotContain("Person").doesNotContain("Staff number");
    }

    @Test
    void namedResultsListWhoHasNotRespondedAndExportAnswersPerPerson() {
        Survey s = survey(1L, false);
        s.setStatus(SurveyStatus.PUBLISHED);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        when(participations.findBySurvey(s)).thenReturn(List.of(
                SurveyParticipation.builder().survey(s).user(ada).respondedAt(NOW).build()));
        SurveyResponse r = SurveyResponse.builder().survey(s).user(ada).submittedAt(NOW).build();
        SurveyAnswer text = SurveyAnswer.builder().response(r).question(s.getQuestions().get(4)).textValue("=cmd()").build();
        SurveyAnswer yes = SurveyAnswer.builder().response(r).question(s.getQuestions().get(3)).choice(0).build();
        r.getAnswers().addAll(List.of(text, yes));
        when(answers.findByResponseSurvey(s)).thenReturn(List.of(text, yes));
        when(responses.findBySurvey(s)).thenReturn(List.of(r));

        Results results = service.results(1L);

        assertThat(results.responseRate()).isEqualTo(50.0);
        assertThat(results.nonRespondents()).extracting(PersonRow::staffName).containsExactly("Bayo Ade");
        assertThat(results.questions().get(3).hidden()).isFalse();
        assertThat(results.questions().get(3).options().get(0).count()).isEqualTo(1);

        String csv = new String(service.resultsCsv(1L), StandardCharsets.UTF_8);
        assertThat(csv).contains("\"Ada Obi\",\"UI/1\"").contains("\"Yes\"")
                // A formula typed into a free-text answer is not run by the spreadsheet.
                .contains("\"'=cmd()\"").doesNotContain("\"=cmd()\"");
    }

    @Test
    void aDraftHasNoResults() {
        Survey s = survey(1L, true);
        s.setStatus(SurveyStatus.DRAFT);
        when(surveys.findById(1L)).thenReturn(Optional.of(s));
        assertThatThrownBy(() -> service.results(1L)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- helpers ----

    private static QuestionRequest rating(String prompt, boolean required) {
        return new QuestionRequest(QuestionType.RATING, prompt, required, null);
    }

    private static SurveyRequest request(SurveyKind kind, List<Long> units, StaffCategory category, boolean anonymous,
                                         boolean publish, List<QuestionRequest> questions) {
        return new SurveyRequest("Staff welfare", "Tell us", kind, category, units, anonymous, TODAY,
                LocalDate.of(2026, 12, 31), questions, publish);
    }

    /** Questions 11-15: single choice (required), multiple choice, rating (required), yes/no, free text. */
    private static Survey survey(Long id, boolean anonymous) {
        Survey s = Survey.builder().title("Welfare").kind(SurveyKind.SURVEY).anonymous(anonymous)
                .opensOn(TODAY.minusDays(1)).closesOn(TODAY.plusDays(10)).status(SurveyStatus.PUBLISHED)
                .publishedAt(NOW).build();
        s.setId(id);
        s.getQuestions().add(question(s, 11L, 0, QuestionType.SINGLE_CHOICE, true, List.of("Good", "Fair", "Poor")));
        s.getQuestions().add(question(s, 12L, 1, QuestionType.MULTIPLE_CHOICE, false, List.of("Food", "Transport", "Health")));
        s.getQuestions().add(question(s, 13L, 2, QuestionType.RATING, true, List.of()));
        s.getQuestions().add(question(s, 14L, 3, QuestionType.YES_NO, false, List.of()));
        s.getQuestions().add(question(s, 15L, 4, QuestionType.TEXT, false, List.of()));
        return s;
    }

    private static SurveyQuestion question(Survey s, Long id, int position, QuestionType type, boolean required,
                                           List<String> options) {
        SurveyQuestion q = SurveyQuestion.builder().survey(s).position(position).type(type).prompt("Question " + id)
                .required(required).options(new ArrayList<>(options)).build();
        q.setId(id);
        return q;
    }

    private static ResponseRequest fullAnswer() {
        return new ResponseRequest(List.of(
                new AnswerRequest(11L, List.of(0), null, null),
                new AnswerRequest(12L, List.of(2, 0, 2), null, null),
                new AnswerRequest(13L, null, 4, null),
                new AnswerRequest(14L, List.of(1), null, null),
                new AnswerRequest(15L, null, null, "  More shade in the car park  ")));
    }

    private static OrgUnit unit(Long id, String name, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code("U" + id).parent(parent).build();
        u.setId(id);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = User.builder().username(first.toLowerCase() + "@uni.edu").firstName(first).lastName(last).build();
        u.setId(id);
        u.setEnabled(true);
        return u;
    }

    private static StaffProfile profile(Long id, User user, String number, StaffCategory category, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(user).staffNumber(number).category(category).orgUnit(unit)
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }
}
