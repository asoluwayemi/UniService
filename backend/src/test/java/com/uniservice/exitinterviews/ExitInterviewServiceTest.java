package com.uniservice.exitinterviews;

import com.uniservice.auth.entity.User;
import com.uniservice.exitinterviews.dto.ExitInterviewDtos.*;
import com.uniservice.exitinterviews.entity.ExitInterview;
import com.uniservice.exitinterviews.entity.ExitInterviewStatus;
import com.uniservice.exitinterviews.entity.ExitReason;
import com.uniservice.exitinterviews.repository.ExitInterviewRepository;
import com.uniservice.exitinterviews.service.ExitInterviewService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.repository.SeparationRequestRepository;
import com.uniservice.separation.service.SeparationApprovedEvent;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExitInterviewServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);

    @Mock private ExitInterviewRepository interviews;
    @Mock private SeparationRequestRepository separations;
    @Mock private NotificationService notifications;

    private ExitInterviewService service;
    private OrgUnit science;
    private OrgUnit physics;
    private User head;      // heads the Faculty of Science, above Physics
    private User hr;
    private User leaver;
    private StaffProfile leaverProfile;
    private long nextId = 100;

    @BeforeEach
    void setUp() {
        service = new ExitInterviewService(interviews, separations, notifications, Clock.fixed(NOW, ZoneOffset.UTC));
        head = user(3L, "Hauwa", "Head");
        hr = user(9L, "Ifeoma", "HR");
        leaver = user(5L, "Ada", "Obi");
        science = unit(1L, "Faculty of Science", null, head);
        physics = unit(2L, "Department of Physics", science, null);
        leaverProfile = profile(10L, leaver, StaffCategory.ACADEMIC, physics);
        lenient().when(interviews.save(any(ExitInterview.class))).thenAnswer(inv -> {
            ExitInterview i = inv.getArgument(0);
            if (i.getId() == null) i.setId(nextId++);
            return i;
        });
    }

    // ---- invitation on approval ----

    @Test
    void approvedResignationInvitesTheLeaverInAppAndByEmail() {
        SeparationRequest r = separation(50L, leaverProfile, SeparationType.RESIGNATION, SeparationStatus.APPROVED);
        when(separations.findById(50L)).thenReturn(Optional.of(r));

        service.onSeparationApproved(new SeparationApprovedEvent(50L, SeparationType.RESIGNATION));

        ArgumentCaptor<ExitInterview> saved = ArgumentCaptor.forClass(ExitInterview.class);
        verify(interviews).save(saved.capture());
        ExitInterview i = saved.getValue();
        assertThat(i.getStatus()).isEqualTo(ExitInterviewStatus.INVITED);
        assertThat(i.getUnitName()).isEqualTo("Department of Physics");
        assertThat(i.getStaffCategory()).isEqualTo(StaffCategory.ACADEMIC);
        assertThat(i.getLastWorkingDay()).isEqualTo(r.getLastWorkingDay());
        // NotificationService.notify stores the in-app notice and emails a copy.
        verify(notifications).notify(eq(leaver), contains("exit questionnaire"), eq("/my-exit-interview"));
    }

    @Test
    void retirementAndEndOfContractAreInvited_butTerminationAndDeathAreNot() {
        for (SeparationType type : SeparationType.values()) {
            reset(interviews, separations, notifications);
            SeparationRequest r = separation(50L, leaverProfile, type, SeparationStatus.APPROVED);
            lenient().when(separations.findById(50L)).thenReturn(Optional.of(r));

            service.onSeparationApproved(new SeparationApprovedEvent(50L, type));

            boolean invited = type == SeparationType.RESIGNATION || type == SeparationType.RETIREMENT
                    || type == SeparationType.CONTRACT_END;
            verify(interviews, invited ? times(1) : never()).save(any());
        }
    }

    @Test
    void anExitIsInvitedOnlyOnce() {
        SeparationRequest r = separation(50L, leaverProfile, SeparationType.RETIREMENT, SeparationStatus.APPROVED);
        when(separations.findById(50L)).thenReturn(Optional.of(r));
        when(interviews.existsBySeparationRequest(r)).thenReturn(true);

        service.onSeparationApproved(new SeparationApprovedEvent(50L, SeparationType.RETIREMENT));

        verify(interviews, never()).save(any());
        verifyNoInteractions(notifications);
    }

    // ---- only the leaver answers ----

    @Test
    void theLeaverAnswers_andTheMainReasonIsNotCountedTwice() {
        ExitInterview i = invitation(leaverProfile, SeparationStatus.APPROVED);

        MyExitInterview mine = service.submit(i.getId(), answer(ExitReason.PAY,
                List.of(ExitReason.PAY, ExitReason.WORKLOAD), 2, true), leaver);

        assertThat(mine.status()).isEqualTo(ExitInterviewStatus.COMPLETED);
        assertThat(mine.open()).isFalse();
        assertThat(i.getSubmittedAt()).isEqualTo(NOW);
        assertThat(i.getOtherReasons()).containsExactly(ExitReason.WORKLOAD);
        assertThat(mine.answers().ratingPay()).isEqualTo(2);
    }

    @Test
    void nobodyElseCanAnswerForTheLeaver_notEvenHr() {
        ExitInterview i = invitation(leaverProfile, SeparationStatus.APPROVED);

        assertThatThrownBy(() -> service.submit(i.getId(), answer(ExitReason.PAY, List.of(), 3, true), hr))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(i.getStatus()).isEqualTo(ExitInterviewStatus.INVITED);
        verify(interviews, never()).save(any());
    }

    @Test
    void theQuestionnaireCannotBeSentTwiceOrAfterTheExitIsCompleted() {
        ExitInterview done = invitation(leaverProfile, SeparationStatus.APPROVED);
        done.setStatus(ExitInterviewStatus.COMPLETED);
        assertThatThrownBy(() -> service.submit(done.getId(), answer(ExitReason.PAY, List.of(), 3, true), leaver))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already");

        ExitInterview closed = invitation(leaverProfile, SeparationStatus.COMPLETED);
        assertThatThrownBy(() -> service.submit(closed.getId(), answer(ExitReason.PAY, List.of(), 3, true), leaver))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("closed");
    }

    @Test
    void onlyOpenInvitationsWaitForTheLeaver() {
        ExitInterview open = invitation(leaverProfile, SeparationStatus.APPROVED);
        ExitInterview closed = invitation(leaverProfile, SeparationStatus.COMPLETED);
        when(interviews.findByStaffProfile_UserOrderByInvitedAtDesc(leaver)).thenReturn(List.of(open, closed));

        assertThat(service.awaitingResponse(leaver)).extracting(MyExitInterview::id).containsExactly(open.getId());
    }

    // ---- heads of unit never read the answers ----

    @Test
    void theHeadOfTheLeaversUnitOrOfAUnitAboveCannotReadOrRecordAnswers() {
        ExitInterview i = invitation(leaverProfile, SeparationStatus.APPROVED);
        service.submit(i.getId(), answer(ExitReason.MANAGEMENT, List.of(), 1, false), leaver);

        assertThatThrownBy(() -> service.detail(i.getId(), head)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.recordInPerson(i.getId(),
                new InPersonRequest("Hauwa Head", TODAY, "notes"), head)).isInstanceOf(AccessDeniedException.class);

        physics.setHead(head);
        science.setHead(null);
        assertThatThrownBy(() -> service.detail(i.getId(), head)).isInstanceOf(AccessDeniedException.class);

        InterviewDetail seen = service.detail(i.getId(), hr);
        assertThat(seen.answers().mainReason()).isEqualTo(ExitReason.MANAGEMENT);
    }

    @Test
    void hrRecordsAnInterviewHeldInPerson() {
        ExitInterview i = invitation(leaverProfile, SeparationStatus.APPROVED);

        InterviewDetail d = service.recordInPerson(i.getId(), new InPersonRequest(" Ifeoma HR ", TODAY.minusDays(1), " Spoke about pay "), hr);

        assertThat(d.interviewer()).isEqualTo("Ifeoma HR");
        assertThat(d.interviewNotes()).isEqualTo("Spoke about pay");
        assertThat(d.interviewRecordedBy()).isEqualTo("Ifeoma HR");
        assertThat(d.summary().heldInPerson()).isTrue();
        assertThatThrownBy(() -> service.recordInPerson(i.getId(), new InPersonRequest("X", TODAY.plusDays(1), null), hr))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hrSeesWhoHasNotResponded_withoutAnyAnswers() {
        ExitInterview pending = invitation(leaverProfile, SeparationStatus.APPROVED);
        when(interviews.findByStatusOrderByInvitedAtDesc(ExitInterviewStatus.INVITED)).thenReturn(List.of(pending));

        List<InterviewSummary> rows = service.list(ExitInterviewStatus.INVITED);

        assertThat(rows).extracting(InterviewSummary::staffName).containsExactly("Ada Obi");
        assertThat(rows.get(0).open()).isTrue();
    }

    // ---- reports: totals only, small groups hidden ----

    @Test
    void groupsWithFewerThanFiveResponsesAreHidden() {
        OrgUnit bursary = unit(4L, "Bursary", null, null);
        List<ExitInterview> all = new ArrayList<>();
        for (int k = 0; k < 6; k++) all.add(answered(physics, StaffCategory.ACADEMIC, ExitReason.PAY, 2, true));
        for (int k = 0; k < 4; k++) all.add(answered(bursary, StaffCategory.NON_ACADEMIC, ExitReason.FAMILY, 4, false));
        ExitInterview notAnswered = invitation(profile(30L, user(30L, "No", "Reply"), StaffCategory.NON_ACADEMIC, bursary),
                SeparationStatus.APPROVED);
        all.add(notAnswered);
        when(interviews.findAllByOrderByInvitedAtDesc()).thenReturn(all);

        Trends t = service.trends(GroupBy.UNIT, null);

        GroupTotals bursaryRow = t.groups().stream().filter(g -> g.label().equals("Bursary")).findFirst().orElseThrow();
        assertThat(bursaryRow.hidden()).isTrue();
        assertThat(bursaryRow.invited()).isEqualTo(5);
        assertThat(bursaryRow.responded()).isEqualTo(4);
        assertThat(bursaryRow.mainReasons()).isEmpty();
        assertThat(bursaryRow.ratings()).isEmpty();
        assertThat(bursaryRow.wouldReturnPercent()).isNull();

        GroupTotals physicsRow = t.groups().stream().filter(g -> g.label().equals("Department of Physics")).findFirst().orElseThrow();
        assertThat(physicsRow.hidden()).isFalse();
        assertThat(physicsRow.mainReasons()).filteredOn(c -> c.reason() == ExitReason.PAY)
                .extracting(ReasonCount::count).containsExactly(6L);
        assertThat(physicsRow.ratings()).filteredOn(a -> a.key().equals("pay"))
                .extracting(RatingAverage::average).containsExactly(2.0);
        assertThat(physicsRow.wouldReturnPercent()).isEqualTo(100.0);

        assertThat(t.overall().invited()).isEqualTo(11);
        assertThat(t.overall().responded()).isEqualTo(10);
        assertThat(t.overall().responseRate()).isEqualTo(90.9);
        assertThat(t.minGroupSize()).isEqualTo(5);

        Trends byCategory = service.trends(GroupBy.CATEGORY, null);
        assertThat(byCategory.groups()).extracting(GroupTotals::label, GroupTotals::hidden)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Academic staff", false),
                        org.assertj.core.groups.Tuple.tuple("Non-academic staff", true));
    }

    @Test
    void theCsvExportHasTotalsOnly_andKeepsSmallGroupsHidden() {
        OrgUnit bursary = unit(4L, "Bursary", null, null);
        List<ExitInterview> all = new ArrayList<>();
        for (int k = 0; k < 5; k++) {
            ExitInterview i = answered(physics, StaffCategory.ACADEMIC, ExitReason.CAREER_GROWTH, 3, true);
            i.setComments("Secret comment " + k);
            all.add(i);
        }
        all.add(answered(bursary, StaffCategory.NON_ACADEMIC, ExitReason.FAMILY, 4, false));
        when(interviews.findAllByOrderByInvitedAtDesc()).thenReturn(all);

        String csv = new String(service.trendsCsv(GroupBy.UNIT, 2026), StandardCharsets.UTF_8);

        assertThat(csv).contains("\"Bursary\",\"1\",\"1\",\"100.0\",\"Hidden: fewer than 5 responses\"");
        assertThat(csv).contains("\"Department of Physics\",\"5\",\"5\",\"100.0\",\"0\",\"5\"");
        assertThat(csv).doesNotContain("Secret comment").doesNotContain("Ada Obi");
    }

    @Test
    void trendsCanBeLimitedToOneYearOrGroupedByYear() {
        List<ExitInterview> all = new ArrayList<>();
        for (int k = 0; k < 5; k++) all.add(answered(physics, StaffCategory.ACADEMIC, ExitReason.PAY, 3, true));
        ExitInterview older = answered(physics, StaffCategory.ACADEMIC, ExitReason.RETIREMENT, 5, true);
        older.setLastWorkingDay(LocalDate.of(2025, 6, 30));
        all.add(older);
        when(interviews.findAllByOrderByInvitedAtDesc()).thenReturn(all);

        assertThat(service.trends(GroupBy.UNIT, 2025).overall().invited()).isEqualTo(1);
        Trends byYear = service.trends(GroupBy.YEAR, 2025);
        assertThat(byYear.year()).isNull();
        assertThat(byYear.years()).containsExactly(2026, 2025);
        assertThat(byYear.groups()).extracting(GroupTotals::label).containsExactly("2026", "2025");
    }

    // ---- helpers ----

    private static QuestionnaireRequest answer(ExitReason main, List<ExitReason> others, int rating, boolean recommend) {
        return new QuestionnaireRequest(main, others, rating, rating, rating, rating, rating, recommend, recommend, "  Thanks  ");
    }

    private ExitInterview answered(OrgUnit unit, StaffCategory category, ExitReason main, int rating, boolean yes) {
        long id = nextId++;
        StaffProfile p = profile(id, user(id, "Staff", String.valueOf(id)), category, unit);
        ExitInterview i = invitation(p, SeparationStatus.COMPLETED);
        i.setStatus(ExitInterviewStatus.COMPLETED);
        i.setMainReason(main);
        i.setRatingJobSatisfaction(rating);
        i.setRatingSupervisor(rating);
        i.setRatingPay(rating);
        i.setRatingTraining(rating);
        i.setRatingFacilities(rating);
        i.setWouldReturn(yes);
        i.setWouldRecommend(yes);
        return i;
    }

    private ExitInterview invitation(StaffProfile p, SeparationStatus separationStatus) {
        SeparationRequest r = separation(nextId++, p, SeparationType.RESIGNATION, separationStatus);
        ExitInterview i = ExitInterview.builder().separationRequest(r).staffProfile(p).orgUnit(p.getOrgUnit())
                .unitName(p.getOrgUnit() == null ? null : p.getOrgUnit().getName()).staffCategory(p.getCategory())
                .separationType(SeparationType.RESIGNATION).lastWorkingDay(r.getLastWorkingDay()).invitedAt(NOW).build();
        i.setId(nextId++);
        lenient().when(interviews.findById(i.getId())).thenReturn(Optional.of(i));
        return i;
    }

    private static SeparationRequest separation(Long id, StaffProfile p, SeparationType type, SeparationStatus status) {
        SeparationRequest r = SeparationRequest.builder().staffProfile(p).separationType(type).status(status)
                .lastWorkingDay(TODAY.plusDays(10)).build();
        r.setId(id);
        return r;
    }

    private static OrgUnit unit(Long id, String name, OrgUnit parent, User head) {
        OrgUnit u = new OrgUnit();
        u.setId(id);
        u.setName(name);
        u.setParent(parent);
        u.setHead(head);
        return u;
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setUsername(first.toLowerCase() + id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setEnabled(true);
        return u;
    }

    private static StaffProfile profile(Long id, User user, StaffCategory category, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(user).staffNumber("UI/" + id).category(category).orgUnit(unit).build();
        p.setId(id);
        return p;
    }
}
