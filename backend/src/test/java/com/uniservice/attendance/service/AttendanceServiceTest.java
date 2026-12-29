package com.uniservice.attendance.service;

import com.uniservice.attendance.dto.AttendanceDtos.*;
import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.calendar.entity.HolidayType;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.repository.PublicHolidayRepository;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Lagos");

    @Mock private AttendanceRecordRepository records;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private LeaveRequestRepository leaves;
    @Mock private PublicHolidayRepository holidays;

    private AttendanceService service;
    private User user;
    private StaffProfile profile;

    private AttendanceService serviceAt(String localDateTime) {
        Clock clock = Clock.fixed(LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant(), ZONE);
        return new AttendanceService(records, staffProfiles, leaves, new WorkCalendar(holidays), clock, "08:30");
    }

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setUsername("u");
        user.setFirstName("Ngozi");
        user.setLastName("Eze");
        profile = StaffProfile.builder().user(user).staffNumber("S-1").category(StaffCategory.NON_ACADEMIC)
                .employmentStatus(EmploymentStatus.ACTIVE).dateOfHire(LocalDate.of(2020, 1, 1)).build();
        profile.setId(7L);
        lenient().when(staffProfiles.findByUser(user)).thenReturn(Optional.of(profile));
        lenient().when(records.save(any(AttendanceRecord.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void clockInOnTimeIsNotLate() {
        service = serviceAt("2027-01-13T08:15:00");
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 13))).thenReturn(Optional.empty());

        AttendanceResponse r = service.clockIn(user);

        assertThat(r.late()).isFalse();
        assertThat(r.workDate()).isEqualTo(LocalDate.of(2027, 1, 13));
    }

    @Test
    void clockInAfterWorkStartIsLate() {
        service = serviceAt("2027-01-13T09:05:00");
        when(records.findByStaffProfileAndWorkDate(any(), any())).thenReturn(Optional.empty());

        assertThat(service.clockIn(user).late()).isTrue();
    }

    @Test
    void lateIsJudgedInLocalTimeNotUtc() {
        // 08:00 Lagos is 07:00 UTC; comparing UTC wall-clock would still pass, but 09:00 Lagos = 08:00 UTC must be late.
        service = serviceAt("2027-01-13T09:00:00");
        when(records.findByStaffProfileAndWorkDate(any(), any())).thenReturn(Optional.empty());
        assertThat(service.clockIn(user).late()).isTrue();
    }

    @Test
    void cannotClockInTwice() {
        service = serviceAt("2027-01-13T08:15:00");
        when(records.findByStaffProfileAndWorkDate(any(), any())).thenReturn(Optional.of(new AttendanceRecord()));

        assertThatThrownBy(() -> service.clockIn(user)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already clocked in");
    }

    @Test
    void clockOutNeedsClockIn() {
        service = serviceAt("2027-01-13T17:00:00");
        when(records.findByStaffProfileAndWorkDate(any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.clockOut(user)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clockOutOnlyOnce() {
        service = serviceAt("2027-01-13T17:00:00");
        AttendanceRecord r = AttendanceRecord.builder().staffProfile(profile).workDate(LocalDate.of(2027, 1, 13))
                .clockIn(Instant.now()).clockOut(Instant.now()).build();
        when(records.findByStaffProfileAndWorkDate(any(), any())).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.clockOut(user)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already clocked out");
    }

    @Test
    void nightShift_clocksOutAfterMidnightOnYesterdaysRecord() {
        service = serviceAt("2027-01-14T06:05:00");
        AttendanceRecord night = AttendanceRecord.builder().staffProfile(profile).workDate(LocalDate.of(2027, 1, 13))
                .clockIn(LocalDateTime.parse("2027-01-13T21:55:00").atZone(ZONE).toInstant()).late(true).build();
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 14))).thenReturn(Optional.empty());
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 13))).thenReturn(Optional.of(night));

        assertThat(service.today(user)).get().extracting(AttendanceResponse::workDate).isEqualTo(LocalDate.of(2027, 1, 13));
        AttendanceResponse out = service.clockOut(user);

        assertThat(out.workDate()).isEqualTo(LocalDate.of(2027, 1, 13));
        assertThat(out.clockOut()).isEqualTo(LocalDateTime.parse("2027-01-14T06:05:00").atZone(ZONE).toInstant());
    }

    @Test
    void yesterdaysForgottenClockOut_isNotClosedTheNextDay() {
        service = serviceAt("2027-01-14T08:10:00");
        AttendanceRecord forgotten = AttendanceRecord.builder().staffProfile(profile).workDate(LocalDate.of(2027, 1, 13))
                .clockIn(LocalDateTime.parse("2027-01-13T08:05:00").atZone(ZONE).toInstant()).build();
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 14))).thenReturn(Optional.empty());
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 13))).thenReturn(Optional.of(forgotten));

        assertThat(service.today(user)).isEmpty();
        assertThatThrownBy(() -> service.clockOut(user)).hasMessageContaining("not clocked in today");
        assertThat(forgotten.getClockOut()).isNull();
    }

    @Test
    void manualEntryRejectsFutureDateAndBackwardsTimes() {
        service = serviceAt("2027-01-13T10:00:00");
        when(staffProfiles.findById(7L)).thenReturn(Optional.of(profile));
        Instant in = LocalDateTime.parse("2027-01-12T08:00:00").atZone(ZONE).toInstant();

        assertThatThrownBy(() -> service.manualEntry(
                new ManualEntryRequest(7L, LocalDate.of(2027, 1, 14), in, null, null), user))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("future");

        when(staffProfiles.findById(7L)).thenReturn(Optional.of(profile));
        assertThatThrownBy(() -> service.manualEntry(
                new ManualEntryRequest(7L, LocalDate.of(2027, 1, 12), in, in.minusSeconds(60), null), user))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("after clock-in");
    }

    @Test
    void manualEntryCreatesFlaggedRecord() {
        service = serviceAt("2027-01-13T10:00:00");
        when(staffProfiles.findById(7L)).thenReturn(Optional.of(profile));
        when(records.findByStaffProfileAndWorkDate(profile, LocalDate.of(2027, 1, 12))).thenReturn(Optional.empty());
        Instant in = LocalDateTime.parse("2027-01-12T09:10:00").atZone(ZONE).toInstant();

        AttendanceResponse r = service.manualEntry(
                new ManualEntryRequest(7L, LocalDate.of(2027, 1, 12), in, in.plusSeconds(8 * 3600), "forgot"), user);

        assertThat(r.manualEntry()).isTrue();
        assertThat(r.late()).isTrue();
        assertThat(r.note()).isEqualTo("forgot");
    }

    @Test
    void reportClassifiesPresentLeaveAndAbsentDaysUpToYesterday() {
        // Today Wed 2027-01-13 -> weekdays Jan 1,4,5,6,7,8,11,12 = 8 working days.
        service = serviceAt("2027-01-13T10:00:00");
        AttendanceRecord onTime = AttendanceRecord.builder().staffProfile(profile).workDate(LocalDate.of(2027, 1, 4))
                .clockIn(LocalDateTime.parse("2027-01-04T08:00:00").atZone(ZONE).toInstant())
                .clockOut(LocalDateTime.parse("2027-01-04T16:00:00").atZone(ZONE).toInstant()).build();
        AttendanceRecord late = AttendanceRecord.builder().staffProfile(profile).workDate(LocalDate.of(2027, 1, 5))
                .clockIn(LocalDateTime.parse("2027-01-05T10:00:00").atZone(ZONE).toInstant()).late(true).build();
        when(records.findByWorkDateBetween(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)))
                .thenReturn(List.of(onTime, late));
        LeaveRequest leave = LeaveRequest.builder().staffProfile(profile).status(LeaveStatus.APPROVED)
                .startDate(LocalDate.of(2027, 1, 6)).endDate(LocalDate.of(2027, 1, 7)).build();
        when(leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                LeaveStatus.APPROVED, LocalDate.of(2027, 1, 31), LocalDate.of(2027, 1, 1))).thenReturn(List.of(leave));
        when(staffProfiles.findByCategoryAndEmploymentStatusIn(eq(StaffCategory.NON_ACADEMIC), anyCollection()))
                .thenReturn(List.of(profile));

        AttendanceReport report = service.report(YearMonth.of(2027, 1));

        assertThat(report.workingDays()).isEqualTo(8);
        StaffAttendanceSummary s = report.staff().get(0);
        assertThat(s.workingDays()).isEqualTo(8);
        assertThat(s.presentDays()).isEqualTo(2);
        assertThat(s.lateDays()).isEqualTo(1);
        assertThat(s.leaveDays()).isEqualTo(2);
        assertThat(s.absentDays()).isEqualTo(4);
        assertThat(s.hoursWorked()).isEqualTo(8.0);
    }

    @Test
    void reportDoesNotCountDaysBeforeHireAsAbsent() {
        service = serviceAt("2027-01-13T10:00:00");
        profile.setDateOfHire(LocalDate.of(2027, 1, 11));
        when(records.findByWorkDateBetween(any(), any())).thenReturn(List.of());
        when(leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of());
        when(staffProfiles.findByCategoryAndEmploymentStatusIn(any(), anyCollection())).thenReturn(List.of(profile));

        StaffAttendanceSummary s = service.report(YearMonth.of(2027, 1)).staff().get(0);

        assertThat(s.workingDays()).isEqualTo(2);
        assertThat(s.absentDays()).isEqualTo(2);
    }

    @Test
    void reportForFutureMonthIsEmptyOfDays() {
        service = serviceAt("2027-01-13T10:00:00");
        when(records.findByWorkDateBetween(any(), any())).thenReturn(List.of());
        when(leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of());
        when(staffProfiles.findByCategoryAndEmploymentStatusIn(any(), anyCollection())).thenReturn(List.of(profile));

        AttendanceReport report = service.report(YearMonth.of(2027, 3));

        assertThat(report.workingDays()).isZero();
        assertThat(report.staff().get(0).absentDays()).isZero();
    }

    @Test
    void holidaysAndTheirOwnUnitsClosuresAreNotAbsences() {
        // Today Wed 2027-01-13 -> weekdays Jan 1,4,5,6,7,8,11,12. Jan 1 is New Year's Day for everyone, Works is closed
        // on Jan 12 (which covers its Generator section) and the Library on Jan 11.
        service = serviceAt("2027-01-13T10:00:00");
        OrgUnit works = OrgUnit.builder().name("Works").build();
        works.setId(1L);
        OrgUnit generators = OrgUnit.builder().name("Generators").parent(works).build();
        generators.setId(2L);
        OrgUnit library = OrgUnit.builder().name("Library").build();
        library.setId(3L);
        profile.setOrgUnit(generators);
        User otherUser = new User();
        otherUser.setId(2L);
        otherUser.setFirstName("Amaka");
        otherUser.setLastName("Obi");
        StaffProfile librarian = StaffProfile.builder().user(otherUser).staffNumber("S-2").category(StaffCategory.NON_ACADEMIC)
                .employmentStatus(EmploymentStatus.ACTIVE).dateOfHire(LocalDate.of(2020, 1, 1)).orgUnit(library).build();
        librarian.setId(8L);

        PublicHoliday newYear = PublicHoliday.builder().holidayDate(LocalDate.of(2027, 1, 1)).name("New Year's Day")
                .type(HolidayType.PUBLIC_HOLIDAY).build();
        PublicHoliday worksClosed = PublicHoliday.builder().holidayDate(LocalDate.of(2027, 1, 12)).name("Works shutdown")
                .type(HolidayType.UNIVERSITY_CLOSURE).units(new java.util.HashSet<>(List.of(works))).build();
        PublicHoliday libraryClosed = PublicHoliday.builder().holidayDate(LocalDate.of(2027, 1, 11)).name("Stocktaking")
                .type(HolidayType.UNIVERSITY_CLOSURE).units(new java.util.HashSet<>(List.of(library))).build();
        when(holidays.findByHolidayDateBetweenOrderByHolidayDateAsc(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)))
                .thenReturn(List.of(newYear, libraryClosed, worksClosed));
        when(records.findByWorkDateBetween(any(), any())).thenReturn(List.of());
        when(leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(any(), any(), any())).thenReturn(List.of());
        when(staffProfiles.findByCategoryAndEmploymentStatusIn(any(), anyCollection())).thenReturn(List.of(profile, librarian));

        AttendanceReport report = service.report(YearMonth.of(2027, 1));

        assertThat(report.workingDays()).isEqualTo(7);
        StaffAttendanceSummary amaka = report.staff().get(0);
        StaffAttendanceSummary ngozi = report.staff().get(1);
        assertThat(ngozi.workingDays()).isEqualTo(6);
        assertThat(ngozi.absentDays()).isEqualTo(6);
        assertThat(amaka.workingDays()).isEqualTo(6);
        assertThat(amaka.absentDays()).isEqualTo(6);
    }
}
