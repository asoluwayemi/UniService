package com.uniservice.roster;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.entity.*;
import com.uniservice.roster.repository.*;
import com.uniservice.roster.service.RosterService;
import com.uniservice.roster.service.RosterSupport;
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

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RosterServiceTest {

    static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    static final LocalDate MON = LocalDate.of(2027, 1, 4);
    static final ZoneId ZONE = ZoneId.of("Africa/Lagos");

    @Mock ShiftTypeRepository shiftTypes;
    @Mock RosterRepository rosters;
    @Mock RosterShiftRepository shifts;
    @Mock ShiftSwapRepository swaps;
    @Mock RosterStaffRepository unitStaff;
    @Mock StaffProfileRepository staffProfiles;
    @Mock OrgUnitRepository units;
    @Mock AttendanceRecordRepository attendance;
    @Mock LeaveRequestRepository leaves;
    @Mock NotificationService notifications;

    RosterService service;
    User actor;
    OrgUnit security;
    Roster roster;
    ShiftType day, night;
    StaffProfile ada, gone;
    List<RosterShift> saved = new ArrayList<>();
    Clock clock = Clock.fixed(MON.plusDays(1).atTime(12, 0).atZone(ZONE).toInstant(), ZONE);

    @BeforeEach
    void setUp() {
        service = new RosterService(shiftTypes, rosters, shifts, swaps, unitStaff, staffProfiles, units, attendance, leaves,
                notifications, new RosterSupport(shifts, leaves, 11), clock);
        actor = new User();
        actor.setId(99L);
        actor.setUsername("hr");
        security = OrgUnit.builder().name("Security").build();
        security.setId(50L);
        roster = Roster.builder().orgUnit(security).title("Week 1").periodStart(MON).periodEnd(MON.plusDays(6)).build();
        roster.setId(5L);
        day = RosterRulesTest.type("Day", "08:00", "16:00", false);
        day.setId(20L);
        day.setOrgUnit(security);
        night = RosterRulesTest.type("Night", "22:00", "06:00", true);
        night.setId(21L);
        night.setOrgUnit(security);
        ada = staff(10, "Ada", EmploymentStatus.ACTIVE);
        gone = staff(11, "Gone", EmploymentStatus.SEPARATED);
        when(units.findById(50L)).thenReturn(Optional.of(security));
        when(rosters.findById(5L)).thenReturn(Optional.of(roster));
        when(rosters.save(any())).thenAnswer(i -> i.getArgument(0));
        when(shiftTypes.findByOrgUnitOrderByStartTimeAscNameAsc(security)).thenReturn(List.of(day, night));
        when(shiftTypes.save(any())).thenAnswer(i -> i.getArgument(0));
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        when(staffProfiles.findById(11L)).thenReturn(Optional.of(gone));
        when(shifts.save(any())).thenAnswer(i -> {
            RosterShift s = i.getArgument(0);
            s.setId(1000L + saved.size());
            saved.add(s);
            return s;
        });
        when(shifts.findTouching(any(), any(), any())).thenAnswer(i -> List.copyOf(saved));
        when(leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of());
    }

    @Test
    void shiftTypes_needConsistentTimes_andKeepThemOnceRostered() {
        assertThatThrownBy(() -> service.createShiftType(new ShiftTypeInput(50L, "Night", "n", LocalTime.of(22, 0), LocalTime.of(6, 0), false, null), actor))
                .hasMessageContaining("crosses midnight");
        ShiftTypeView v = service.createShiftType(new ShiftTypeInput(50L, "Night", "n", LocalTime.of(22, 0), LocalTime.of(6, 0), true, null), actor);
        assertThat(v.code()).isEqualTo("N");
        assertThat(v.hours()).isEqualTo(8.0);

        when(shiftTypes.findById(20L)).thenReturn(Optional.of(day));
        when(shifts.existsByShiftType(day)).thenReturn(true);
        assertThatThrownBy(() -> service.updateShiftType(20L, new ShiftTypeInput(50L, "Day", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), false, true), actor))
                .hasMessageContaining("times cannot change");
        assertThat(service.updateShiftType(20L, new ShiftTypeInput(50L, "Day duty", "D", LocalTime.of(8, 0), LocalTime.of(16, 0), false, false), actor).active())
                .isFalse();
    }

    @Test
    void rosters_coverAtMostAMonth() {
        assertThatThrownBy(() -> service.create(new RosterInput(50L, "Too long", MON, MON.plusDays(31), null), actor))
                .hasMessageContaining("at most 31 days");
        assertThat(service.create(new RosterInput(50L, "January", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), null), actor).status())
                .isEqualTo(RosterStatus.DRAFT);
    }

    @Test
    void assign_addsShiftsWithClashWarnings_andSkipsWhatCannotBeAdded() {
        AssignResult r = service.assign(5L, new AssignRequest(List.of(
                new ShiftEntry(10L, 20L, MON, null),             // Mon day
                new ShiftEntry(10L, 21L, MON, null),             // Mon night: 6h rest after the day shift
                new ShiftEntry(10L, 20L, MON, null),             // duplicate
                new ShiftEntry(10L, 20L, MON.plusDays(9), null), // outside the roster
                new ShiftEntry(11L, 20L, MON, null),             // not serving
                new ShiftEntry(10L, 99L, MON, null))), actor);   // not this unit's shift

        assertThat(r.added()).hasSize(2);
        assertThat(r.added().get(0).warnings()).containsExactly("Only 6h rest before the Night shift on Mon 4 Jan (22:00–06:00)");
        assertThat(r.added().get(1).endsAt()).isEqualTo(MON.plusDays(1).atTime(6, 0));
        assertThat(r.skipped()).hasSize(4);
        assertThat(r.skipped()).anyMatch(s -> s.contains("already on the Day shift"));
        assertThat(r.skipped()).anyMatch(s -> s.contains("outside the roster's dates"));
        assertThat(r.skipped()).anyMatch(s -> s.contains("not serving"));
        verifyNoInteractions(notifications); // a draft roster tells nobody
    }

    @Test
    void publish_tellsEachPersonOnce_andNeedsShifts() {
        when(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(roster)).thenReturn(List.of());
        assertThatThrownBy(() -> service.publish(5L, actor)).hasMessageContaining("Add some shifts");

        service.assign(5L, new AssignRequest(List.of(new ShiftEntry(10L, 20L, MON, null), new ShiftEntry(10L, 20L, MON.plusDays(1), null))), actor);
        when(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(roster)).thenReturn(saved);
        RosterSummary s = service.publish(5L, actor);
        assertThat(s.status()).isEqualTo(RosterStatus.PUBLISHED);
        verify(notifications, times(1)).notify(eq(ada.getUser()), contains("you have 2 shifts"), eq("/my-shifts"));
        assertThatThrownBy(() -> service.publish(5L, actor)).hasMessageContaining("already published");
    }

    @Test
    void copyFrom_movesShiftsByTheGapBetweenStartDates() {
        Roster next = Roster.builder().orgUnit(security).title("Week 2").periodStart(MON.plusDays(7)).periodEnd(MON.plusDays(13)).build();
        next.setId(6L);
        when(rosters.findById(6L)).thenReturn(Optional.of(next));
        RosterShift monday = RosterShift.builder().roster(roster).shiftType(day).staffProfile(ada).shiftDate(MON)
                .startsAt(day.startOn(MON)).endsAt(day.endOn(MON)).build();
        when(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(roster)).thenReturn(List.of(monday));

        AssignResult r = service.copyFrom(6L, 5L, actor);
        assertThat(r.added()).singleElement().satisfies(v -> assertThat(v.shiftDate()).isEqualTo(MON.plusDays(7)));
    }

    @Test
    void searchStaff_looksOutsideTheUnit_andNeedsTwoCharacters() {
        OrgUnit clinic = OrgUnit.builder().name("Clinic").build();
        clinic.setId(51L);
        StaffProfile nurse = staff(12, "Ngozi", EmploymentStatus.ACTIVE);
        nurse.setOrgUnit(clinic);
        when(unitStaff.searchOutside(eq(security), eq("ngo"), any(), any())).thenReturn(List.of(nurse));

        assertThat(service.searchStaff(5L, "n")).isEmpty();
        assertThat(service.searchStaff(5L, "  NGO ")).singleElement().satisfies(o -> {
            assertThat(o.name()).isEqualTo("Ngozi Test");
            assertThat(o.unitName()).isEqualTo("Clinic");
        });
    }

    @Test
    void borrowedStaff_canBeRostered_andJoinTheGrid() {
        StaffProfile nurse = staff(12, "Ngozi", EmploymentStatus.ACTIVE);
        when(staffProfiles.findById(12L)).thenReturn(Optional.of(nurse));
        when(unitStaff.findInUnit(eq(security), any())).thenReturn(List.of(ada));

        AssignResult r = service.assign(5L, new AssignRequest(List.of(new ShiftEntry(12L, 21L, MON, null))), actor);
        assertThat(r.added()).hasSize(1);

        when(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(roster)).thenReturn(saved);
        assertThat(service.detail(5L).staff()).extracting(StaffOption::name).containsExactly("Ada Test", "Ngozi Test");
    }

    @Test
    void attendance_comparesEachShiftWithItsDay() {
        RosterShift monday = RosterShift.builder().roster(roster).shiftType(day).staffProfile(ada).shiftDate(MON)
                .startsAt(day.startOn(MON)).endsAt(day.endOn(MON)).build();
        monday.setId(1L);
        when(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(roster)).thenReturn(List.of(monday));
        AttendanceRecord rec = AttendanceRecord.builder().staffProfile(ada).workDate(MON)
                .clockIn(MON.atTime(8, 0).atZone(ZONE).toInstant()).clockOut(MON.atTime(18, 0).atZone(ZONE).toInstant()).build();
        when(attendance.findByWorkDateBetween(MON, MON.plusDays(6))).thenReturn(List.of(rec));

        List<ShiftAttendance> rows = service.attendance(5L);
        assertThat(rows).singleElement().satisfies(a -> {
            assertThat(a.status()).isEqualTo("ON_TIME");
            assertThat(a.extraMinutes()).isEqualTo(120);
        });
    }

    private static StaffProfile staff(long id, String first, EmploymentStatus status) {
        User u = new User();
        u.setId(id + 100);
        u.setFirstName(first);
        u.setLastName("Test");
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).employmentStatus(status).build();
        p.setId(id);
        return p;
    }
}
