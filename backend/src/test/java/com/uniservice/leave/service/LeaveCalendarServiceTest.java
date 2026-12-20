package com.uniservice.leave.service;

import com.uniservice.auth.entity.User;
import com.uniservice.leave.dto.LeaveCalendarDtos.*;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.service.OrgUnitService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaveCalendarServiceTest {

    @Mock private LeaveRequestRepository leave;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private OrgUnitService orgUnits;

    private LeaveCalendarService service;

    private final LocalDate from = LocalDate.of(2027, 3, 1);
    private final LocalDate to = LocalDate.of(2027, 3, 31);

    private User head;
    private OrgUnit faculty, physics, chemistry, other;
    private StaffProfile ada, bola, chidi, dayo, eze;

    @BeforeEach
    void setUp() {
        service = new LeaveCalendarService(leave, staffProfiles, orgUnits);
        head = user(1L, "Head", "Person");
        faculty = unit(10L, "Faculty of Science", null);
        physics = unit(11L, "Physics", faculty);
        chemistry = unit(12L, "Chemistry", faculty);
        other = unit(20L, "Law", null);
        ada = staff(101L, "Ada", physics);
        bola = staff(102L, "Bola", physics);
        chidi = staff(103L, "Chidi", physics);
        dayo = staff(104L, "Dayo", chemistry);
        eze = staff(105L, "Eze", other);
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bola, chidi, dayo, eze));
        lenient().when(orgUnits.listAll()).thenReturn(List.of(faculty, physics, chemistry, other));
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        return u;
    }

    private static OrgUnit unit(Long id, String name, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code(name).type(OrgUnitType.DEPARTMENT).parent(parent).build();
        u.setId(id);
        return u;
    }

    private static StaffProfile staff(Long id, String first, OrgUnit unit) {
        StaffProfile p = StaffProfile.builder().user(user(id + 1000, first, "Staff")).orgUnit(unit).staffNumber("S" + id).build();
        p.setId(id);
        return p;
    }

    private static LeaveRequest leaveOf(Long id, StaffProfile p, LeaveType type, String start, String end, LeaveStatus status) {
        LeaveRequest r = LeaveRequest.builder().staffProfile(p).leaveType(type)
                .startDate(LocalDate.parse(start)).endDate(LocalDate.parse(end))
                .numberOfDays(1).reason("private reason").status(status).build();
        r.setId(id);
        return r;
    }

    private Query query(Long unitId, LeaveType type, boolean pending, int clash) {
        return new Query(from, to, unitId, type, pending, clash);
    }

    @Test
    void teamCalendarCountsAwayStaffAndFlagsClashes() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of(10L, 11L, 12L));
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(LeaveStatus.APPROVED), to, from))
                .thenReturn(List.of(
                        leaveOf(1L, ada, LeaveType.ANNUAL, "2027-03-02", "2027-03-05", LeaveStatus.APPROVED),
                        leaveOf(2L, bola, LeaveType.SICK, "2027-03-04", "2027-03-04", LeaveStatus.APPROVED),
                        leaveOf(3L, eze, LeaveType.ANNUAL, "2027-03-04", "2027-03-04", LeaveStatus.APPROVED)));

        CalendarView view = service.team(head, query(null, null, false, 50));

        assertThat(view.scope()).isEqualTo(Scope.TEAM);
        assertThat(view.staffCount()).isEqualTo(4);
        assertThat(view.entries()).extracting(Entry::staffName).containsExactly("Ada Staff", "Bola Staff");
        assertThat(view.days()).hasSize(31);
        Day march3 = view.days().get(2);
        assertThat(march3.awayCount()).isEqualTo(1);
        assertThat(march3.clash()).isFalse();
        Day march4 = view.days().get(3);
        assertThat(march4.awayCount()).isEqualTo(2);
        assertThat(march4.clash()).isTrue();
        assertThat(march4.clashUnits()).containsExactly(new ClashUnit(11L, "Physics", 2, 3));
        assertThat(view.units()).extracting(UnitOption::name).containsExactly("Chemistry", "Faculty of Science", "Physics");
    }

    @Test
    void pendingLeaveIsCountedSeparatelyWhenAskedFor() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of(10L, 11L, 12L));
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(LeaveStatus.APPROVED, LeaveStatus.PENDING), to, from))
                .thenReturn(List.of(
                        leaveOf(1L, ada, LeaveType.ANNUAL, "2027-03-02", "2027-03-02", LeaveStatus.APPROVED),
                        leaveOf(2L, bola, LeaveType.ANNUAL, "2027-03-02", "2027-03-02", LeaveStatus.PENDING)));

        CalendarView view = service.team(head, query(null, null, true, 50));

        Day march2 = view.days().get(1);
        assertThat(march2.awayCount()).isEqualTo(1);
        assertThat(march2.pendingCount()).isEqualTo(1);
        assertThat(march2.clash()).isTrue();
        assertThat(view.includePending()).isTrue();
    }

    @Test
    void unitFilterIncludesSubUnitsAndLeaveTypeFilterApplies() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of(10L, 11L, 12L));
        when(orgUnits.getById(12L)).thenReturn(chemistry);
        when(orgUnits.descendantOrgUnitIds(chemistry)).thenReturn(Set.of(12L));
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(anyCollection(), eq(to), eq(from)))
                .thenReturn(List.of(
                        leaveOf(1L, ada, LeaveType.ANNUAL, "2027-03-02", "2027-03-02", LeaveStatus.APPROVED),
                        leaveOf(4L, dayo, LeaveType.STUDY, "2027-03-02", "2027-03-03", LeaveStatus.APPROVED),
                        leaveOf(5L, dayo, LeaveType.ANNUAL, "2027-03-20", "2027-03-21", LeaveStatus.APPROVED)));

        CalendarView view = service.team(head, query(12L, LeaveType.STUDY, false, 30));

        assertThat(view.unitName()).isEqualTo("Chemistry");
        assertThat(view.staffCount()).isEqualTo(1);
        assertThat(view.entries()).extracting(Entry::leaveRequestId).containsExactly(4L);
    }

    @Test
    void headCannotFilterOnAUnitOutsideTheirSubtree() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of(10L, 11L, 12L));
        assertThatThrownBy(() -> service.team(head, query(20L, null, false, 30))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void someoneWhoHeadsNothingHasNoTeamCalendar() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of());
        assertThatThrownBy(() -> service.team(head, query(null, null, false, 30))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void universityCalendarCoversEveryUnit() {
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(LeaveStatus.APPROVED), to, from))
                .thenReturn(List.of(leaveOf(3L, eze, LeaveType.ANNUAL, "2027-03-04", "2027-03-04", LeaveStatus.APPROVED)));

        CalendarView view = service.university(query(null, null, false, 30));

        assertThat(view.scope()).isEqualTo(Scope.UNIVERSITY);
        assertThat(view.staffCount()).isEqualTo(5);
        assertThat(view.entries()).singleElement().satisfies(e -> {
            assertThat(e.unitName()).isEqualTo("Law");
            assertThat(e.leaveType()).isEqualTo(LeaveType.ANNUAL);
        });
    }

    @Test
    void staffSeeTheirOwnUnitWithoutLeaveTypesOrPendingLeave() {
        User me = ada.getUser();
        when(staffProfiles.findByUser(me)).thenReturn(Optional.of(ada));
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List.of(LeaveStatus.APPROVED), to, from))
                .thenReturn(List.of(
                        leaveOf(2L, bola, LeaveType.SICK, "2027-03-04", "2027-03-04", LeaveStatus.APPROVED),
                        leaveOf(4L, dayo, LeaveType.STUDY, "2027-03-04", "2027-03-04", LeaveStatus.APPROVED)));

        CalendarView view = service.myUnit(me, from, to);

        assertThat(view.scope()).isEqualTo(Scope.MY_UNIT);
        assertThat(view.units()).extracting(UnitOption::name).containsExactly("Physics");
        assertThat(view.entries()).singleElement().satisfies(e -> {
            assertThat(e.staffName()).isEqualTo("Bola Staff");
            assertThat(e.leaveType()).isNull();
        });
    }

    @Test
    void staffWithoutAUnitSeeAnEmptyCalendar() {
        User me = user(9L, "No", "Unit");
        when(staffProfiles.findByUser(me)).thenReturn(Optional.empty());
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(anyCollection(), any(), any())).thenReturn(List.of());

        CalendarView view = service.myUnit(me, from, to);

        assertThat(view.entries()).isEmpty();
        assertThat(view.staffCount()).isZero();
    }

    @Test
    void rejectsBadDateRanges() {
        User me = ada.getUser();
        assertThatThrownBy(() -> service.myUnit(me, to, from)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.myUnit(me, from, from.plusDays(100))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void outOfRangeClashShareFallsBackToTheDefault() {
        when(orgUnits.descendantOrgUnitIdsForHeadedUnits(head)).thenReturn(Set.of(11L));
        when(leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(anyCollection(), any(), any())).thenReturn(List.of());
        assertThat(service.team(head, query(null, null, false, 0)).clashPercent()).isEqualTo(LeaveCalendarService.DEFAULT_CLASH_PERCENT);
    }
}
