package com.uniservice.roster;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.entity.LeaveType;
import com.uniservice.roster.dto.RosterDtos.ShiftAttendance;
import com.uniservice.roster.entity.Roster;
import com.uniservice.roster.entity.RosterShift;
import com.uniservice.roster.entity.ShiftType;
import com.uniservice.roster.service.RosterRules;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RosterRulesTest {

    static final LocalDate MON = LocalDate.of(2027, 1, 4);
    static final Duration REST = Duration.ofHours(11);
    static final ZoneId ZONE = ZoneId.of("Africa/Lagos");

    static ShiftType type(String name, String start, String end, boolean overnight) {
        return ShiftType.builder().name(name).code(name.substring(0, 1)).startTime(LocalTime.parse(start))
                .endTime(LocalTime.parse(end)).crossesMidnight(overnight).build();
    }

    static final ShiftType DAY = type("Day", "08:00", "16:00", false);
    static final ShiftType NIGHT = type("Night", "22:00", "06:00", true);

    static StaffProfile staff(long id) {
        User u = new User();
        u.setId(id + 100);
        u.setFirstName("Staff");
        u.setLastName("No" + id);
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("UI/" + id).build();
        p.setId(id);
        return p;
    }

    static RosterShift shift(long id, StaffProfile p, ShiftType t, LocalDate day) {
        RosterShift s = RosterShift.builder().roster(new Roster()).shiftType(t).staffProfile(p).shiftDate(day)
                .startsAt(t.startOn(day)).endsAt(t.endOn(day)).build();
        s.setId(id);
        return s;
    }

    @Test
    void shiftTypes_mustTickCrossesMidnightExactlyWhenTheyEndNextDay() {
        assertThat(RosterRules.shiftTypeProblem(LocalTime.of(22, 0), LocalTime.of(6, 0), false)).contains("crosses midnight");
        assertThat(RosterRules.shiftTypeProblem(LocalTime.of(8, 0), LocalTime.of(16, 0), true)).isNotNull();
        assertThat(RosterRules.shiftTypeProblem(LocalTime.of(22, 0), LocalTime.of(6, 0), true)).isNull();
        assertThat(RosterRules.shiftTypeProblem(LocalTime.of(8, 0), LocalTime.of(16, 0), false)).isNull();
        assertThat(NIGHT.endOn(MON)).isEqualTo(MON.plusDays(1).atTime(6, 0));
        assertThat(RosterRules.hours(NIGHT)).isEqualTo(8.0);
    }

    @Test
    void clashes_findLeaveOverlapAndShortRest() {
        StaffProfile ada = staff(1);
        RosterShift night = shift(1, ada, NIGHT, MON);                 // Mon 22:00 – Tue 06:00
        RosterShift dayAfter = shift(2, ada, DAY, MON.plusDays(1));    // Tue 08:00: 2h after the night
        RosterShift overlap = shift(3, ada, type("Late", "20:00", "23:30", false), MON);
        LeaveRequest leave = LeaveRequest.builder().staffProfile(ada).leaveType(LeaveType.ANNUAL).status(LeaveStatus.APPROVED)
                .startDate(MON).endDate(MON.plusDays(2)).build();

        List<String> out = RosterRules.clashes(night, List.of(night, dayAfter, overlap), List.of(leave), REST);

        assertThat(out).hasSize(3);
        assertThat(out.get(0)).startsWith("On approved annual leave");
        assertThat(out).anyMatch(w -> w.startsWith("Overlaps the Late shift"));
        assertThat(out).contains("Only 2h rest before the Day shift on Tue 5 Jan (08:00–16:00)");
    }

    @Test
    void clashes_ignoreShiftsMovingAwayAndEnoughRest() {
        StaffProfile ada = staff(1);
        RosterShift day = shift(1, ada, DAY, MON);
        RosterShift nextDay = shift(2, ada, DAY, MON.plusDays(1));     // 16h rest: fine
        RosterShift sameNight = shift(3, ada, NIGHT, MON);             // 6h after the day shift
        assertThat(RosterRules.clashes(MON, day.getStartsAt(), day.getEndsAt(), List.of(day, nextDay, sameNight),
                List.of(), REST, Set.of(1L, 3L))).isEmpty();
        assertThat(RosterRules.clashes(MON, day.getStartsAt(), day.getEndsAt(), List.of(sameNight), List.of(), REST, Set.of()))
                .containsExactly("Only 6h rest before the Night shift on Mon 4 Jan (22:00–06:00)");
    }

    @Test
    void attendance_comparesClockTimesWithTheShift() {
        RosterShift s = shift(1, staff(1), DAY, MON);
        LocalDateTime evening = MON.atTime(20, 0);
        AttendanceRecord late = AttendanceRecord.builder().workDate(MON)
                .clockIn(MON.atTime(8, 20).atZone(ZONE).toInstant()).clockOut(MON.atTime(17, 30).atZone(ZONE).toInstant()).build();

        ShiftAttendance a = RosterRules.compare(s, late, false, evening, ZONE);
        assertThat(a.status()).isEqualTo("LATE");
        assertThat(a.lateMinutes()).isEqualTo(20);
        assertThat(a.extraMinutes()).isEqualTo(90);
        assertThat(a.earlyLeaveMinutes()).isZero();

        AttendanceRecord onTime = AttendanceRecord.builder().workDate(MON)
                .clockIn(MON.atTime(8, 4).atZone(ZONE).toInstant()).clockOut(MON.atTime(15, 0).atZone(ZONE).toInstant()).build();
        ShiftAttendance b = RosterRules.compare(s, onTime, false, evening, ZONE);
        assertThat(b.status()).isEqualTo("ON_TIME");
        assertThat(b.earlyLeaveMinutes()).isEqualTo(60);
        assertThat(b.extraMinutes()).isZero();

        assertThat(RosterRules.compare(s, null, false, evening, ZONE).status()).isEqualTo("ABSENT");
        assertThat(RosterRules.compare(s, null, true, evening, ZONE).status()).isEqualTo("ON_LEAVE");
        assertThat(RosterRules.compare(s, null, false, MON.atTime(7, 0), ZONE).status()).isEqualTo("UPCOMING");
        assertThat(RosterRules.compare(s, null, false, MON.atTime(9, 0), ZONE).status()).isEqualTo("IN_PROGRESS");
    }
}
