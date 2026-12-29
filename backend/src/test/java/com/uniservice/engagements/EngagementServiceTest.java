package com.uniservice.engagements;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.auth.service.RefreshTokenService;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.engagements.config.EngagementProperties;
import com.uniservice.engagements.dto.EngagementDtos.*;
import com.uniservice.engagements.entity.*;
import com.uniservice.engagements.repository.EngagementReminderRepository;
import com.uniservice.engagements.repository.EngagementRepository;
import com.uniservice.engagements.service.EngagementService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EngagementServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private EngagementRepository engagements;
    @Mock private EngagementReminderRepository reminders;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private UserRepository users;
    @Mock private RefreshTokenService refreshTokens;
    @Mock private NotificationService notifications;

    private final EngagementProperties props = new EngagementProperties();
    private EngagementService service;

    private User hr, head, worker;
    private OrgUnit unit;
    private StaffProfile profile;
    private final List<Engagement> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new EngagementService(engagements, reminders, staffProfiles, orgUnits, users, refreshTokens, notifications,
                props, Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        hr = user(1L, "hr");
        head = user(2L, "head");
        worker = user(3L, "worker");
        unit = OrgUnit.builder().name("Works Department").head(head).build();
        unit.setId(50L);
        profile = StaffProfile.builder().user(worker).staffNumber("CAS/1").employmentType(EmploymentType.PART_TIME)
                .employmentStatus(EmploymentStatus.ACTIVE).build();
        profile.setId(10L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(profile));
        lenient().when(orgUnits.findById(50L)).thenReturn(Optional.of(unit));
        lenient().when(engagements.findByStaffProfileOrderByStartDateDesc(any())).thenAnswer(inv -> List.copyOf(stored));
        lenient().when(engagements.findByRenewedFrom(any())).thenReturn(Optional.empty());
        lenient().when(engagements.save(any())).thenAnswer(inv -> {
            Engagement e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(100L + stored.size());
                stored.add(e);
            }
            return e;
        });
        lenient().when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
    }

    @Test
    void creatingAnEngagementCopiesTypeAndDatesOntoTheStaffRecord() {
        EngagementResponse r = service.create(input(EngagementType.VISITING, TODAY, TODAY.plusMonths(6)), hr);

        assertThat(r.state()).isEqualTo("ACTIVE");
        assertThat(r.headName()).isEqualTo("Head User");
        assertThat(profile.getEmploymentType()).isEqualTo(EmploymentType.ADJUNCT);
        assertThat(profile.getContractStartDate()).isEqualTo(TODAY);
        assertThat(profile.getContractEndDate()).isEqualTo(TODAY.plusMonths(6));
        verify(notifications).notify(eq(worker), contains("engaged as Mason"), eq("/staff/me"));
    }

    @Test
    void fullTimeStaffAndOverlappingEngagementsAreRefused() {
        profile.setEmploymentType(EmploymentType.FULL_TIME);
        assertThatThrownBy(() -> service.create(input(EngagementType.CASUAL, TODAY, TODAY.plusDays(30)), hr))
                .hasMessageContaining("full-time appointment");

        profile.setEmploymentType(EmploymentType.CONTRACT);
        service.create(input(EngagementType.CASUAL, TODAY, TODAY.plusDays(30)), hr);
        assertThatThrownBy(() -> service.create(input(EngagementType.CASUAL, TODAY.plusDays(30), TODAY.plusDays(60)), hr))
                .hasMessageContaining("overlaps");
    }

    @Test
    void hrCannotManageTheirOwnEngagement() {
        assertThatThrownBy(() -> service.create(input(EngagementType.CASUAL, TODAY, TODAY.plusDays(30)), worker))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void renewalIsANewEngagementLinkedToTheOldOneStartingTheDayAfter() {
        Engagement old = existing(TODAY.minusMonths(6), TODAY.plusDays(10));

        EngagementResponse next = service.renew(old.getId(),
                new RenewInput(null, TODAY.plusMonths(12), null, null, null, null, new BigDecimal("9000"), null, null, "Good work"), hr);

        assertThat(old.getStatus()).isEqualTo(EngagementStatus.RENEWED);
        assertThat(old.getDecidedBy()).isEqualTo("hr");
        assertThat(next.renewedFromId()).isEqualTo(old.getId());
        assertThat(next.startDate()).isEqualTo(TODAY.plusDays(11));
        assertThat(next.rate()).isEqualByComparingTo("9000");
        assertThat(next.roleTitle()).isEqualTo(old.getRoleTitle());
        assertThat(profile.getContractEndDate()).isEqualTo(TODAY.plusMonths(12));
    }

    @Test
    void aRenewalStartingEarlyCutsTheOldEngagementShort() {
        Engagement old = existing(TODAY.minusMonths(6), TODAY.plusDays(40));

        service.renew(old.getId(), new RenewInput(TODAY.plusDays(5), TODAY.plusMonths(12), null, null, null, null, null, null, null, null), hr);

        assertThat(old.getEndDate()).isEqualTo(TODAY.plusDays(4));
    }

    @Test
    void remindersGoToTheHeadAndHrOnceEachAndOnlyTheMostUrgentForLateEntries() {
        Engagement e = existing(TODAY.minusMonths(3), TODAY.plusDays(20)); // past the 60 and 30 day marks already
        when(engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)).thenReturn(List.of(e));
        when(reminders.wasSent(any(), anyInt())).thenReturn(false);

        assertThat(service.sendReminders()).isEqualTo(1);

        ArgumentCaptor<EngagementReminder> saved = ArgumentCaptor.forClass(EngagementReminder.class);
        verify(reminders, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(EngagementReminder::getDaysBefore).containsExactly(30, 60);
        verify(notifications).notify(eq(head), contains("ends on " + TODAY.plusDays(20) + " (20 days)"), eq("/my-unit-engagements"));
        verify(notifications).notify(eq(hr), contains("Renew it or let it expire"), eq("/engagements/manage"));

        when(reminders.wasSent(e, 30)).thenReturn(true);
        assertThat(service.sendReminders()).isZero();
    }

    @Test
    void noRemindersOnceHrDecidedToLetItExpire() {
        Engagement e = existing(TODAY.minusMonths(3), TODAY.plusDays(5));
        when(engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)).thenReturn(List.of(e));

        service.letExpire(e.getId(), new LetExpireInput("Project finished"), hr);

        assertThat(service.sendReminders()).isZero();
        verify(notifications).notify(eq(worker), contains("will not be renewed"), anyString());
    }

    @Test
    void anEngagementThatEndsDisablesAccessAndARenewalRestoresIt() {
        Engagement e = existing(TODAY.minusMonths(3), TODAY.minusDays(1));
        when(engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)).thenReturn(List.of(e));

        assertThat(service.expireEnded()).isEqualTo(1);

        assertThat(e.getStatus()).isEqualTo(EngagementStatus.EXPIRED);
        assertThat(e.isAccessDeactivated()).isTrue();
        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.SEPARATED);
        assertThat(worker.isEnabled()).isFalse();
        verify(refreshTokens).revokeAll(worker);

        service.renew(e.getId(), new RenewInput(TODAY, TODAY.plusMonths(3), null, null, null, null, null, null, null, null), hr);

        assertThat(profile.getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
        assertThat(worker.isEnabled()).isTrue();
        assertThat(e.isAccessDeactivated()).isFalse();
        assertThat(e.getStatus()).isEqualTo(EngagementStatus.RENEWED);
    }

    @Test
    void accessStaysWhenAnotherEngagementFollows() {
        Engagement ended = existing(TODAY.minusMonths(3), TODAY.minusDays(1));
        existing(TODAY, TODAY.plusMonths(2));
        when(engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)).thenReturn(List.of(ended));

        service.expireEnded();

        assertThat(ended.isAccessDeactivated()).isFalse();
        assertThat(worker.isEnabled()).isTrue();
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void theHeadIsAskedToAdviseAndHrSeesTheQueue() {
        Engagement e = existing(TODAY.minusMonths(3), TODAY.plusDays(25));
        when(engagements.findByStatusOrderByEndDateAsc(EngagementStatus.ACTIVE)).thenReturn(List.of(e));

        List<PendingAction> forHead = service.pendingActions(head, Set.of());
        assertThat(forHead).extracting(PendingAction::link).containsExactly("/my-unit-engagements");
        assertThat(service.pendingActions(hr, Set.of(EngagementService.MANAGE)))
                .extracting(PendingAction::title, PendingAction::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Temporary engagements ending: renew or let expire", 1));

        service.recommend(e.getId(), new RecommendInput(HeadRecommendation.RENEW, null), head);
        assertThat(service.pendingActions(head, Set.of())).isEmpty();
        verify(notifications).notify(eq(hr), contains("advises renewing"), eq("/engagements/manage"));
    }

    @Test
    void onlyTheUnitHeadMayAdviseAndLettingExpireNeedsAReason() {
        Engagement e = existing(TODAY.minusMonths(3), TODAY.plusDays(25));
        assertThatThrownBy(() -> service.recommend(e.getId(), new RecommendInput(HeadRecommendation.RENEW, null), hr))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.recommend(e.getId(), new RecommendInput(HeadRecommendation.LET_EXPIRE, " "), head))
                .hasMessageContaining("why");
    }

    // ---- helpers ----

    private EngagementInput input(EngagementType type, LocalDate start, LocalDate end) {
        return new EngagementInput(10L, type, 50L, "Mason", start, end, PayBasis.DAILY, new BigDecimal("5000"),
                "Works budget", "CC-12", null);
    }

    private Engagement existing(LocalDate start, LocalDate end) {
        Engagement e = Engagement.builder().staffProfile(profile).engagementType(EngagementType.CASUAL).orgUnit(unit)
                .roleTitle("Mason").startDate(start).endDate(end).payBasis(PayBasis.DAILY).rate(new BigDecimal("5000"))
                .fundingSource("Works budget").build();
        e.setId(100L + stored.size());
        stored.add(e);
        lenient().when(engagements.findById(e.getId())).thenReturn(Optional.of(e));
        return e;
    }

    private static User user(Long id, String username) {
        User u = User.builder().username(username).email(username + "@uni.test").firstName(Character.toUpperCase(username.charAt(0)) + username.substring(1))
                .lastName("User").enabled(true).build();
        u.setId(id);
        return u;
    }
}
