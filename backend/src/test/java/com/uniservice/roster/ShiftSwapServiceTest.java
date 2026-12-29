package com.uniservice.roster;

import com.uniservice.auth.entity.Permission;
import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.entity.*;
import com.uniservice.roster.repository.RosterShiftRepository;
import com.uniservice.roster.repository.RosterStaffRepository;
import com.uniservice.roster.repository.ShiftSwapRepository;
import com.uniservice.roster.service.RosterService;
import com.uniservice.roster.service.RosterSupport;
import com.uniservice.roster.service.ShiftSwapService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShiftSwapServiceTest {

    static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    static final LocalDate MON = LocalDate.of(2027, 1, 4);

    @Mock ShiftSwapRepository swaps;
    @Mock RosterShiftRepository shifts;
    @Mock RosterStaffRepository unitStaff;
    @Mock StaffProfileRepository staffProfiles;
    @Mock LeaveRequestRepository leaves;
    @Mock NotificationService notifications;
    @Mock RosterService rosters;

    ShiftSwapService service;
    User head, adaUser, bayoUser, manager;
    StaffProfile ada, bayo;
    OrgUnit security;
    Roster roster;
    ShiftType day, night;
    RosterShift adaNight, bayoDay;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        RosterSupport support = new RosterSupport(shifts, leaves, 11);
        service = new ShiftSwapService(swaps, shifts, unitStaff, staffProfiles, notifications, support, rosters, clock);
        head = user(1, "Head", "Security");
        adaUser = user(2, "Ada", "Obi");
        bayoUser = user(3, "Bayo", "Ade");
        manager = user(4, "Roster", "Manager");
        Role hr = Role.builder().name("HR_ADMIN").build();
        hr.getPermissions().add(Permission.builder().name("ROSTER_MANAGE").build());
        manager.getRoles().add(hr);
        security = OrgUnit.builder().name("Security").head(head).build();
        security.setId(50L);
        ada = staff(10, adaUser);
        bayo = staff(11, bayoUser);
        roster = Roster.builder().orgUnit(security).title("Week 1").periodStart(MON).periodEnd(MON.plusDays(6))
                .status(RosterStatus.PUBLISHED).build();
        roster.setId(5L);
        day = RosterRulesTest.type("Day", "08:00", "16:00", false);
        day.setId(20L);
        night = RosterRulesTest.type("Night", "22:00", "06:00", true);
        night.setId(21L);
        adaNight = shift(100, ada, night, MON);
        bayoDay = shift(101, bayo, day, MON.plusDays(2));
        when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        when(staffProfiles.findByUser(bayoUser)).thenReturn(Optional.of(bayo));
        when(staffProfiles.findById(11L)).thenReturn(Optional.of(bayo));
        when(shifts.findById(100L)).thenReturn(Optional.of(adaNight));
        when(shifts.findById(101L)).thenReturn(Optional.of(bayoDay));
        when(shifts.findTouching(any(), any(), any())).thenReturn(List.of());
        when(leaves.findByStaffProfileAndStatusIn(any(), any())).thenReturn(List.of());
        when(swaps.findOpenFor(any(), any())).thenReturn(List.of());
        when(swaps.save(any())).thenAnswer(i -> {
            ShiftSwap w = i.getArgument(0);
            if (w.getId() == null) w.setId(900L);
            return w;
        });
    }

    @Test
    void fullSwap_colleagueAccepts_thenHeadApproves_andTheShiftsChangeHands() {
        SwapView asked = service.request(100L, new SwapInput(11L, 101L, "Family event"), adaUser);
        assertThat(asked.status()).isEqualTo(SwapStatus.PENDING_COLLEAGUE);
        assertThat(asked.supervisorName()).isEqualTo("Head Security");
        verify(notifications).notify(eq(bayoUser), contains("asks you to take their Night shift"), eq("/my-shifts"));

        ShiftSwap w = swapFrom(asked);
        when(swaps.findById(900L)).thenReturn(Optional.of(w));
        assertThatThrownBy(() -> service.decide(900L, new SwapDecision(true, null), head))
                .isInstanceOf(IllegalArgumentException.class);

        service.answer(900L, new SwapAnswer(true, "Happy to"), bayoUser);
        assertThat(w.getStatus()).isEqualTo(SwapStatus.PENDING_SUPERVISOR);
        verify(notifications).notify(eq(head), contains("ask to swap"), eq("/rosters/swaps"));

        when(swaps.findByStatusOrderByCreatedAtAscIdAsc(SwapStatus.PENDING_SUPERVISOR)).thenReturn(List.of(w));
        assertThat(service.countAwaitingDecision(head)).isEqualTo(1);
        assertThat(service.countAwaitingDecision(manager)).isZero(); // the unit has a head, so the head decides

        SwapView done = service.decide(900L, new SwapDecision(true, null), head);
        assertThat(done.status()).isEqualTo(SwapStatus.APPROVED);
        assertThat(adaNight.getStaffProfile()).isSameAs(bayo);
        assertThat(bayoDay.getStaffProfile()).isSameAs(ada);
        verify(shifts, times(2)).save(any(RosterShift.class));
    }

    @Test
    void onlyTheColleagueAnswers_andOnlyTheRequesterCancels() {
        ShiftSwap w = swapFrom(service.request(100L, new SwapInput(11L, null, "Exam"), adaUser));
        when(swaps.findById(900L)).thenReturn(Optional.of(w));
        assertThatThrownBy(() -> service.answer(900L, new SwapAnswer(true, null), adaUser)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.cancel(900L, bayoUser)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.cancel(900L, adaUser).status()).isEqualTo(SwapStatus.CANCELLED);
    }

    @Test
    void cannotSwapSomeoneElsesShift_orAStartedOne_orTwiceAtOnce() {
        assertThatThrownBy(() -> service.request(101L, new SwapInput(10L, null, "x"), adaUser)).isInstanceOf(AccessDeniedException.class);

        RosterShift past = shift(102, ada, day, TODAY);
        when(shifts.findById(102L)).thenReturn(Optional.of(past));
        assertThatThrownBy(() -> service.request(102L, new SwapInput(11L, null, "x"), adaUser)).hasMessageContaining("already started");

        when(swaps.findOpenFor(any(), any())).thenReturn(List.of(new ShiftSwap()));
        assertThatThrownBy(() -> service.request(100L, new SwapInput(11L, null, "x"), adaUser)).hasMessageContaining("already open");
    }

    @Test
    void rejecting_needsAReason_andWithNoHeadARosterManagerDecides() {
        security.setHead(null);
        ShiftSwap w = swapFrom(service.request(100L, new SwapInput(11L, null, "x"), adaUser));
        w.setStatus(SwapStatus.PENDING_SUPERVISOR);
        when(swaps.findById(900L)).thenReturn(Optional.of(w));
        assertThatThrownBy(() -> service.decide(900L, new SwapDecision(false, "  "), manager)).hasMessageContaining("reason");
        assertThatThrownBy(() -> service.decide(900L, new SwapDecision(true, null), head)).isInstanceOf(AccessDeniedException.class);
        SwapView v = service.decide(900L, new SwapDecision(false, "Short-staffed that night"), manager);
        assertThat(v.status()).isEqualTo(SwapStatus.REJECTED);
        assertThat(adaNight.getStaffProfile()).isSameAs(ada);
    }

    @Test
    void openSwaps_showTheClashesTheyWouldCause() {
        RosterShift bayoEarly = shift(103, bayo, RosterRulesTest.type("Early", "06:00", "14:00", false), MON.plusDays(1));
        when(shifts.findTouching(eq(List.of(bayo)), any(), any())).thenReturn(List.of(bayoEarly));
        SwapView v = service.request(100L, new SwapInput(11L, null, "x"), adaUser);
        assertThat(v.warnings()).containsExactly("Bayo Ade: No rest before the Early shift on Tue 5 Jan (06:00–14:00)");
    }

    @Test
    void dashboard_listsRequestsToAnswer_theNextShift_andSwapsToApprove() {
        ShiftSwap w = swapFrom(service.request(100L, new SwapInput(11L, null, "x"), adaUser));
        when(swaps.findByColleagueAndStatus(bayo, SwapStatus.PENDING_COLLEAGUE)).thenReturn(List.of(w));
        when(rosters.upcomingFor(bayo, 2)).thenReturn(List.of(bayoDay));
        List<PendingAction> forBayo = service.pendingActions(bayoUser, Set.of());
        assertThat(forBayo).extracting(PendingAction::title).containsExactly(
                "Answer a shift swap request from Ada Obi", "Your next shift: Day shift on Wed 6 Jan (08:00–16:00)");

        w.setStatus(SwapStatus.PENDING_SUPERVISOR);
        when(swaps.findByStatusOrderByCreatedAtAscIdAsc(SwapStatus.PENDING_SUPERVISOR)).thenReturn(List.of(w));
        assertThat(service.pendingActions(head, Set.of())).singleElement()
                .satisfies(a -> {
                    assertThat(a.title()).isEqualTo("Shift swaps to approve");
                    assertThat(a.count()).isEqualTo(1);
                });
    }

    // ---- helpers ----

    private ShiftSwap swapFrom(SwapView v) {
        org.mockito.ArgumentCaptor<ShiftSwap> c = org.mockito.ArgumentCaptor.forClass(ShiftSwap.class);
        verify(swaps, atLeastOnce()).save(c.capture());
        return c.getAllValues().stream().filter(x -> x.getId().equals(v.id())).findFirst().orElseThrow();
    }

    private RosterShift shift(long id, StaffProfile p, ShiftType t, LocalDate d) {
        RosterShift s = RosterShift.builder().roster(roster).shiftType(t).staffProfile(p).shiftDate(d)
                .startsAt(t.startOn(d)).endsAt(t.endOn(d)).build();
        s.setId(id);
        return s;
    }

    private static User user(long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        return u;
    }

    private static StaffProfile staff(long id, User u) {
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }
}
