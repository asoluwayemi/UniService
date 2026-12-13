package com.uniservice.discipline;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.discipline.dto.DisciplineDtos.*;
import com.uniservice.discipline.entity.*;
import com.uniservice.discipline.repository.DisciplinaryCaseRepository;
import com.uniservice.discipline.service.DisciplineService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.separation.dto.SeparationDtos.SubmitSeparationRequest;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.separation.service.SeparationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DisciplineServiceTest {

    @Mock private DisciplinaryCaseRepository cases;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private SeparationService separations;
    @Mock private NotificationService notifications;

    private DisciplineService service;
    private final LocalDate today = LocalDate.of(2027, 3, 1);
    private User staffUser;
    private User hr;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new DisciplineService(cases, staffProfiles, users, separations, notifications,
                Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        staffUser = new User();
        staffUser.setId(1L);
        staffUser.setUsername("staff");
        staffUser.setFirstName("Ada");
        staffUser.setLastName("Obi");
        hr = new User();
        hr.setId(2L);
        hr.setUsername("hr");
        profile = StaffProfile.builder().user(staffUser).staffNumber("S-1").employmentStatus(EmploymentStatus.ACTIVE).build();
        profile.setId(10L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        lenient().when(cases.save(any(DisciplinaryCase.class))).thenAnswer(i -> {
            DisciplinaryCase c = i.getArgument(0);
            if (c.getId() == null) c.setId(30L);
            return c;
        });
    }

    private DisciplinaryCase existing(CaseStatus status) {
        DisciplinaryCase c = DisciplinaryCase.builder().staffProfile(profile).category(CaseCategory.ABSENTEEISM)
                .allegation("Absent without leave").incidentDate(today.minusDays(20)).responseDueDate(today.plusDays(5))
                .status(status).build();
        c.setId(30L);
        lenient().when(cases.findById(30L)).thenReturn(Optional.of(c));
        return c;
    }

    private DisciplinaryCase decided(CaseOutcome outcome, int daysAgo) {
        DisciplinaryCase c = existing(CaseStatus.DECIDED);
        c.setOutcome(outcome);
        c.setDecidedAt(today.minusDays(daysAgo).atStartOfDay(ZoneOffset.UTC).toInstant());
        return c;
    }

    private DecisionRequest decision(CaseOutcome outcome) {
        return new DecisionRequest(outcome, "Notes", "Panel minutes", null, null);
    }

    @Test
    void open_issuesQueryAndNotifiesStaff() {
        CaseResponse r = service.open(10L, new OpenCaseRequest(CaseCategory.ABSENTEEISM, "Absent for 5 days",
                today.minusDays(3), today.plusDays(7)), hr);

        assertThat(r.status()).isEqualTo(CaseStatus.QUERY_ISSUED);
        assertThat(r.openedBy()).isEqualTo("hr");
        verify(notifications).notify(eq(staffUser), contains(today.plusDays(7).toString()), eq("/my-cases"));
    }

    @Test
    void open_refusesPastResponseDeadline() {
        assertThatThrownBy(() -> service.open(10L, new OpenCaseRequest(CaseCategory.MISCONDUCT, "x",
                today.minusDays(3), today), hr)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("due date");
    }

    @Test
    void open_refusesSeparatedStaff() {
        profile.setEmploymentStatus(EmploymentStatus.SEPARATED);

        assertThatThrownBy(() -> service.open(10L, new OpenCaseRequest(CaseCategory.MISCONDUCT, "x",
                today.minusDays(3), today.plusDays(7)), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void respond_recordsReplyAndNotifiesHr() {
        existing(CaseStatus.QUERY_ISSUED);
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        CaseResponse r = service.respond(30L, new StatementRequest("I was in hospital"), staffUser);

        assertThat(r.status()).isEqualTo(CaseStatus.RESPONDED);
        assertThat(r.staffResponse()).isEqualTo("I was in hospital");
        verify(notifications).notify(eq(hr), contains("replied"), eq("/discipline"));
    }

    @Test
    void respond_onlyByTheStaffMember() {
        existing(CaseStatus.QUERY_ISSUED);

        assertThatThrownBy(() -> service.respond(30L, new StatementRequest("x"), hr)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void decide_refused_beforeReplyOrDeadline() {
        existing(CaseStatus.QUERY_ISSUED);

        assertThatThrownBy(() -> service.decide(30L, decision(CaseOutcome.WRITTEN_WARNING), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reply");
    }

    @Test
    void decide_allowed_afterDeadlineWithoutReply() {
        DisciplinaryCase c = existing(CaseStatus.QUERY_ISSUED);
        c.setResponseDueDate(today.minusDays(1));

        assertThat(service.decide(30L, decision(CaseOutcome.WRITTEN_WARNING), hr).status()).isEqualTo(CaseStatus.DECIDED);
    }

    @Test
    void decide_noCase_closesImmediately() {
        existing(CaseStatus.RESPONDED);

        CaseResponse r = service.decide(30L, decision(CaseOutcome.NO_CASE), hr);

        assertThat(r.status()).isEqualTo(CaseStatus.CLOSED);
        assertThat(r.canAppeal()).isFalse();
    }

    @Test
    void decide_suspension_requiresDatesAndSuspendsStaff() {
        existing(CaseStatus.RESPONDED);
        assertThatThrownBy(() -> service.decide(30L, decision(CaseOutcome.SUSPENSION), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("start and an end");

        CaseResponse r = service.decide(30L, new DecisionRequest(CaseOutcome.SUSPENSION, null, null, today, today.plusDays(13)), hr);

        assertThat(r.status()).isEqualTo(CaseStatus.DECIDED);
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.SUSPENDED);
        verify(staffProfiles).save(profile);
    }

    @Test
    void staffView_hidesHearingNotes() {
        DisciplinaryCase c = decided(CaseOutcome.WRITTEN_WARNING, 1);
        c.setHearingNotes("Internal minutes");
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(cases.findByStaffProfileOrderByCreatedAtDesc(profile)).thenReturn(List.of(c));

        CaseResponse mine = service.mine(staffUser).get(0);

        assertThat(mine.hearingNotes()).isNull();
        assertThat(mine.canAppeal()).isTrue();
        assertThat(mine.appealDeadline()).isEqualTo(today.minusDays(1).plusDays(DisciplineService.APPEAL_DAYS));
    }

    @Test
    void appeal_withinWindow() {
        decided(CaseOutcome.FINAL_WARNING, 3);

        assertThat(service.appeal(30L, new StatementRequest("The panel ignored my medical note"), staffUser).status())
                .isEqualTo(CaseStatus.APPEALED);
    }

    @Test
    void appeal_refused_afterWindow() {
        decided(CaseOutcome.FINAL_WARNING, DisciplineService.APPEAL_DAYS + 1);

        assertThatThrownBy(() -> service.appeal(30L, new StatementRequest("late"), staffUser))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no longer");
    }

    @Test
    void appealOverturned_liftsSuspension() {
        DisciplinaryCase c = decided(CaseOutcome.SUSPENSION, 2);
        c.setStatus(CaseStatus.APPEALED);
        profile.setEmploymentStatus(EmploymentStatus.SUSPENDED);

        CaseResponse r = service.decideAppeal(30L, new AppealDecisionRequest(AppealOutcome.OVERTURNED, "New evidence"), hr);

        assertThat(r.status()).isEqualTo(CaseStatus.DECIDED);
        assertThat(r.appealOutcome()).isEqualTo(AppealOutcome.OVERTURNED);
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
    }

    @Test
    void close_refused_whileAppealWindowOpen() {
        decided(CaseOutcome.WRITTEN_WARNING, 2);

        assertThatThrownBy(() -> service.close(30L, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("appeal window");
    }

    @Test
    void close_refused_whileAppealPending() {
        decided(CaseOutcome.WRITTEN_WARNING, 2).setStatus(CaseStatus.APPEALED);

        assertThatThrownBy(() -> service.close(30L, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("appeal");
    }

    @Test
    void close_dismissal_startsTerminationExit() {
        decided(CaseOutcome.DISMISSAL, DisciplineService.APPEAL_DAYS + 1);

        CaseResponse r = service.close(30L, hr);

        assertThat(r.status()).isEqualTo(CaseStatus.CLOSED);
        ArgumentCaptor<SubmitSeparationRequest> exit = ArgumentCaptor.forClass(SubmitSeparationRequest.class);
        verify(separations).initiate(eq(10L), exit.capture(), eq(hr));
        assertThat(exit.getValue().separationType()).isEqualTo(SeparationType.TERMINATION);
        assertThat(exit.getValue().lastWorkingDay()).isEqualTo(today);
    }

    @Test
    void close_overturnedDismissal_doesNotStartExit() {
        DisciplinaryCase c = decided(CaseOutcome.DISMISSAL, 3);
        c.setAppealOutcome(AppealOutcome.OVERTURNED);

        assertThat(service.close(30L, hr).status()).isEqualTo(CaseStatus.CLOSED);
        verifyNoInteractions(separations);
    }

    @Test
    void liftSuspension_returnsStaffToActive() {
        decided(CaseOutcome.SUSPENSION, 20);
        profile.setEmploymentStatus(EmploymentStatus.SUSPENDED);

        service.liftSuspension(30L, hr);

        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
    }

    @Test
    void liftSuspension_refused_whenNotSuspended() {
        decided(CaseOutcome.WRITTEN_WARNING, 20);

        assertThatThrownBy(() -> service.liftSuspension(30L, hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void withdraw_onlyBeforeDecision() {
        existing(CaseStatus.RESPONDED);
        assertThat(service.withdraw(30L, new CommentRequest("Resolved informally"), hr).status()).isEqualTo(CaseStatus.WITHDRAWN);

        decided(CaseOutcome.WRITTEN_WARNING, 1);
        assertThatThrownBy(() -> service.withdraw(30L, new CommentRequest(null), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void scheduleHearing_refusesPastDate() {
        existing(CaseStatus.RESPONDED);

        assertThatThrownBy(() -> service.scheduleHearing(30L, new HearingRequest(today.minusDays(1), "Dean, HR"), hr))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(service.scheduleHearing(30L, new HearingRequest(today.plusDays(3), "Dean, HR"), hr).status())
                .isEqualTo(CaseStatus.HEARING_SCHEDULED);
    }
}
