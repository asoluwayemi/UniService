package com.uniservice.committees;

import com.uniservice.auth.entity.User;
import com.uniservice.committees.dto.CommitteeDtos.*;
import com.uniservice.committees.entity.*;
import com.uniservice.committees.repository.*;
import com.uniservice.committees.service.CommitteeService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommitteeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T09:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);

    @Mock private CommitteeRepository committees;
    @Mock private CommitteeMemberRepository members;
    @Mock private CommitteeMeetingRepository meetings;
    @Mock private CommitteeAttendanceRepository attendance;
    @Mock private CommitteeActionItemRepository actions;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;

    private CommitteeService service;
    private Committee senate;
    private User ada, bayo, chidi, dayo, hr;
    private StaffProfile adaP, bayoP, chidiP, dayoP;
    private CommitteeMember adaSeat, formerSeat;
    private CommitteeMeeting held;
    private final List<CommitteeMember> seats = new ArrayList<>();
    private final List<CommitteeActionItem> savedActions = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new CommitteeService(committees, members, meetings, attendance, actions, staffProfiles, orgUnits,
                storage, notifications, Clock.fixed(NOW, ZoneOffset.UTC));
        ada = user(1L, "Ada", "Obi");      // current member
        bayo = user(2L, "Bayo", "Ade");    // secretary, not a member
        chidi = user(3L, "Chidi", "Eze");  // no seat at all
        dayo = user(4L, "Dayo", "Lawal");  // seat ended
        hr = user(9L, "Hauwa", "Bello");   // HR, no staff record
        adaP = profile(10L, ada, "UI/1");
        bayoP = profile(11L, bayo, "UI/2");
        chidiP = profile(12L, chidi, "UI/3");
        dayoP = profile(13L, dayo, "UI/4");
        when(staffProfiles.findByUser(hr)).thenReturn(Optional.empty());

        senate = Committee.builder().name("Senate").type(CommitteeType.SENATE).secretary(bayoP).build();
        senate.setId(100L);
        when(committees.findById(100L)).thenReturn(Optional.of(senate));

        adaSeat = seat(200L, adaP, MemberRole.CHAIR, TODAY.minusYears(1), TODAY.plusDays(30));
        formerSeat = seat(201L, dayoP, MemberRole.MEMBER, TODAY.minusYears(2), null);
        formerSeat.setEndedOn(TODAY.minusDays(10));
        when(members.findByCommitteeOrderByTermStartAsc(senate)).thenReturn(seats);
        when(members.save(any())).thenAnswer(inv -> {
            CommitteeMember m = inv.getArgument(0);
            seats.add(m);
            return m;
        });

        held = CommitteeMeeting.builder().committee(senate).title("Regular meeting").startsAt(LocalDateTime.of(2026, 12, 1, 10, 0))
                .agenda("1. Results").minutes("Results approved").status(MeetingStatus.HELD)
                .minutesDocument(StoredDocument.builder().storageKey("abc").originalFilename("minutes.pdf").build()).build();
        held.setId(300L);
        when(meetings.findById(300L)).thenReturn(Optional.of(held));
        when(meetings.findByCommitteeOrderByStartsAtDesc(senate)).thenReturn(List.of(held));
        when(meetings.save(any())).thenAnswer(inv -> {
            CommitteeMeeting m = inv.getArgument(0);
            if (m.getId() == null) m.setId(301L);
            return m;
        });
        when(attendance.findByMeeting(any())).thenReturn(List.of());
        when(actions.findByMeetingOrderByCreatedAtAsc(any())).thenAnswer(inv -> savedActions);
        when(actions.save(any())).thenAnswer(inv -> {
            CommitteeActionItem a = inv.getArgument(0);
            if (a.getId() == null) a.setId(400L + savedActions.size());
            savedActions.add(a);
            return a;
        });
    }

    // ---- who may read minutes ----

    @Test
    void nonMembersCannotReadMeetingsMinutesOrTheMinutesFile() {
        assertThatThrownBy(() -> service.meeting(300L, chidi, false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.minutesFile(300L, chidi, false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.detail(100L, chidi, false)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(storage);
    }

    @Test
    void formerMembersLoseAccessToMinutes() {
        assertThatThrownBy(() -> service.meeting(300L, dayo, false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.minutesFile(300L, dayo, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void membersSecretaryAndManagersCanReadMinutes() {
        assertThat(service.meeting(300L, ada, false).minutes()).isEqualTo("Results approved");
        assertThat(service.meeting(300L, bayo, false).minutesFileName()).isEqualTo("minutes.pdf");
        assertThat(service.minutesFile(300L, hr, true).getStorageKey()).isEqualTo("abc");
        // HR without a verified session (manager=false) is treated like anyone else
        assertThatThrownBy(() -> service.meeting(300L, hr, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void detailTellsTheSecretaryTheyCanRunMeetingsButNotMembership() {
        CommitteeDetail asSecretary = service.detail(100L, bayo, false);
        assertThat(asSecretary.canManageMeetings()).isTrue();
        assertThat(asSecretary.canManageMembers()).isFalse();
        CommitteeDetail asMember = service.detail(100L, ada, false);
        assertThat(asMember.canManageMeetings()).isFalse();
        assertThat(asMember.members()).extracting(MemberView::staffName).containsExactly("Ada Obi", "Dayo Lawal");
        assertThat(asMember.members().get(0).endingSoon()).isTrue();
        assertThat(asMember.members().get(1).current()).isFalse();
    }

    // ---- meetings ----

    @Test
    void schedulingNotifiesCurrentMembersButNotFormerOnesOrTheSecretaryWhoScheduledIt() {
        MeetingView m = service.schedule(100L, new MeetingRequest("Special meeting", LocalDateTime.of(2027, 1, 10, 14, 0),
                "Senate Chamber", "1. Budget"), bayo, false);

        assertThat(m.status()).isEqualTo(MeetingStatus.SCHEDULED);
        verify(notifications).notify(eq(ada), eq("Senate: Special meeting on 10 Jan 2027, 14:00 at Senate Chamber"), eq("/committees/100"));
        verify(notifications, never()).notify(eq(dayo), anyString(), anyString());
        verify(notifications, never()).notify(eq(bayo), anyString(), anyString());
    }

    @Test
    void ordinaryMembersCannotScheduleOrRecordMinutes() {
        MeetingRequest req = new MeetingRequest("X", LocalDateTime.of(2027, 1, 10, 14, 0), null, null);
        assertThatThrownBy(() -> service.schedule(100L, req, ada, false)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.recordMinutes(300L, new MinutesRequest("x"), ada, false))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(notifications);
    }

    @Test
    void minutesCannotBeRecordedBeforeTheMeetingStarts() {
        held.setStatus(MeetingStatus.SCHEDULED);
        held.setStartsAt(LocalDateTime.of(2027, 1, 5, 10, 0));
        assertThatThrownBy(() -> service.recordMinutes(300L, new MinutesRequest("x"), bayo, false))
                .isInstanceOf(IllegalArgumentException.class);

        held.setStartsAt(LocalDateTime.of(2026, 12, 18, 10, 0));
        MeetingView m = service.recordMinutes(300L, new MinutesRequest("  Agreed  "), bayo, false);
        assertThat(m.status()).isEqualTo(MeetingStatus.HELD);
        assertThat(m.minutes()).isEqualTo("Agreed");
    }

    @Test
    void schedulingInThePastIsRefused() {
        assertThatThrownBy(() -> service.schedule(100L, new MeetingRequest("Late", LocalDateTime.of(2026, 12, 1, 9, 0), null, null), hr, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- action items ----

    @Test
    void actionsGoOnlyToMembersOrTheSecretary_andTheOwnerIsNotified() {
        when(staffProfiles.findById(12L)).thenReturn(Optional.of(chidiP));
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(adaP));
        assertThatThrownBy(() -> service.addAction(300L, new ActionRequest("Draft report", 12L, null), bayo, false))
                .isInstanceOf(IllegalArgumentException.class);

        MeetingView m = service.addAction(300L, new ActionRequest("Draft report", 10L, TODAY.plusDays(14)), bayo, false);

        assertThat(m.actions()).extracting(ActionView::ownerName).containsExactly("Ada Obi");
        verify(notifications).notify(eq(ada), contains("Draft report"), eq("/my-committees"));
    }

    @Test
    void onlyTheOwnerOrTheSecretaryCanMarkAnActionDone() {
        CommitteeActionItem item = CommitteeActionItem.builder().meeting(held).description("Draft report").owner(adaP)
                .dueOn(TODAY.minusDays(1)).build();
        item.setId(450L);
        when(actions.findById(450L)).thenReturn(Optional.of(item));

        assertThatThrownBy(() -> service.markDone(450L, chidi, false)).isInstanceOf(AccessDeniedException.class);
        ActionView done = service.markDone(450L, ada, false);

        assertThat(done.status()).isEqualTo(ActionItemStatus.DONE);
        assertThat(done.completedBy()).isEqualTo("Ada Obi");
        assertThat(done.overdue()).isFalse();
        assertThatThrownBy(() -> service.markDone(450L, ada, false)).isInstanceOf(IllegalArgumentException.class);
    }

    // ---- members and terms ----

    @Test
    void termsEndingListsOnlyCurrentSeatsEndingWithinSixtyDays() {
        CommitteeMember later = seat(202L, chidiP, MemberRole.MEMBER, TODAY.minusYears(1), TODAY.plusDays(90));
        CommitteeMember expired = seat(203L, bayoP, MemberRole.MEMBER, TODAY.minusYears(1), TODAY.minusDays(1));
        when(members.findByEndedOnIsNullAndTermEndIsNotNull()).thenReturn(List.of(adaSeat, later, expired));

        List<TermEnding> ending = service.termsEnding();

        assertThat(ending).extracting(TermEnding::staffName).containsExactly("Ada Obi");
        assertThat(ending.get(0).daysLeft()).isEqualTo(30);
        assertThat(service.countTermsEnding()).isEqualTo(1);
    }

    @Test
    void aSecondOverlappingSeatForTheSamePersonIsRefused() {
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(adaP));
        assertThatThrownBy(() -> service.addMember(100L, new MemberRequest(10L, MemberRole.MEMBER, MembershipBasis.ELECTED,
                TODAY, null), hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void addingAMemberNotifiesThem() {
        when(staffProfiles.findById(12L)).thenReturn(Optional.of(chidiP));
        CommitteeDetail d = service.addMember(100L, new MemberRequest(12L, MemberRole.EX_OFFICIO, MembershipBasis.BY_OFFICE,
                TODAY, TODAY.plusYears(2)), hr);
        assertThat(d.members()).extracting(MemberView::staffName).contains("Chidi Eze");
        verify(notifications).notify(eq(chidi), eq("You have been added to Senate as an ex-officio member"), eq("/committees/100"));
    }

    @Test
    void dissolvingEndsSeatsAndBlocksNewMeetings() {
        service.dissolve(100L, hr);
        assertThat(senate.getStatus()).isEqualTo(CommitteeStatus.DISSOLVED);
        assertThat(adaSeat.getEndedOn()).isEqualTo(TODAY);
        assertThatThrownBy(() -> service.schedule(100L, new MeetingRequest("X", LocalDateTime.of(2027, 1, 10, 14, 0), null, null), hr, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- my committees ----

    @Test
    void myCommitteesListsSeatsUpcomingMeetingsAndMyActions() {
        CommitteeMeeting next = CommitteeMeeting.builder().committee(senate).title("Next").startsAt(LocalDateTime.of(2027, 1, 3, 10, 0)).build();
        next.setId(302L);
        when(members.findByStaffProfile(adaP)).thenReturn(List.of(adaSeat));
        when(committees.findBySecretary(adaP)).thenReturn(List.of());
        when(meetings.findByCommitteeInOrderByStartsAtDesc(any())).thenReturn(List.of(next, held));
        CommitteeActionItem item = CommitteeActionItem.builder().meeting(held).description("Draft report").owner(adaP).build();
        item.setId(450L);
        when(actions.findByOwnerOrderByDueOnAsc(adaP)).thenReturn(List.of(item));

        MyCommittees mine = service.mine(ada);

        assertThat(mine.memberships()).extracting(MyMembership::committeeName).containsExactly("Senate");
        assertThat(mine.upcoming()).extracting(MeetingBrief::title).containsExactly("Next");
        assertThat(mine.recent()).extracting(MeetingBrief::hasMinutes).containsExactly(true);
        assertThat(mine.actions()).extracting(ActionView::description).containsExactly("Draft report");
    }

    @Test
    void theSecretaryWithoutASeatStillSeesTheCommittee() {
        when(members.findByStaffProfile(bayoP)).thenReturn(List.of());
        when(committees.findBySecretary(bayoP)).thenReturn(List.of(senate));
        when(meetings.findByCommitteeInOrderByStartsAtDesc(any())).thenReturn(List.of());
        when(actions.findByOwnerOrderByDueOnAsc(bayoP)).thenReturn(List.of());

        MyCommittees mine = service.mine(bayo);

        assertThat(mine.memberships()).singleElement().satisfies(m -> {
            assertThat(m.secretary()).isTrue();
            assertThat(m.role()).isEqualTo(MemberRole.SECRETARY);
        });
    }

    // ---- helpers ----

    private CommitteeMember seat(Long id, StaffProfile p, MemberRole role, LocalDate start, LocalDate end) {
        CommitteeMember m = CommitteeMember.builder().committee(senate).staffProfile(p).role(role)
                .basis(MembershipBasis.APPOINTED).termStart(start).termEnd(end).build();
        m.setId(id);
        if (!id.equals(202L) && !id.equals(203L)) seats.add(m);
        return m;
    }

    private StaffProfile profile(Long id, User u, String number) {
        StaffProfile p = new StaffProfile();
        p.setId(id);
        p.setUser(u);
        p.setStaffNumber(number);
        when(staffProfiles.findByUser(u)).thenReturn(Optional.of(p));
        return p;
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        u.setEnabled(true);
        return u;
    }
}
