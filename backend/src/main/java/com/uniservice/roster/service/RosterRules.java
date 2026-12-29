package com.uniservice.roster.service;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.roster.dto.RosterDtos.ShiftAttendance;
import com.uniservice.roster.entity.RosterShift;
import com.uniservice.roster.entity.ShiftType;
import com.uniservice.staff.entity.StaffProfile;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** The roster's rules, kept free of the database so they can be tested on their own. */
public final class RosterRules {
    private RosterRules() {}

    /** The longest roster period: a month. */
    public static final int MAX_PERIOD_DAYS = 31;
    /** Clocking in up to this many minutes after the shift starts still counts as on time. */
    public static final int LATE_GRACE_MINUTES = 5;

    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    /** Why the times cannot make a shift type, or null if they can. A shift that ends at or before its start crosses midnight. */
    public static String shiftTypeProblem(LocalTime start, LocalTime end, boolean crossesMidnight) {
        boolean wraps = !end.isAfter(start);
        if (wraps && !crossesMidnight) return "The shift ends at or before it starts. Tick 'crosses midnight' for a shift that ends the next day.";
        if (!wraps && crossesMidnight) return "A shift that crosses midnight must end earlier in the day than it starts";
        return null;
    }

    public static double hours(ShiftType t) {
        long minutes = Duration.between(t.startOn(LocalDate.EPOCH), t.endOn(LocalDate.EPOCH)).toMinutes();
        return Math.round(minutes / 6.0) / 10.0;
    }

    /**
     * Clashes for one person working from {@code start} to {@code end} on {@code day}: approved leave covering the day,
     * another of their shifts overlapping it, or less than {@code minRest} between it and another shift.
     * {@code others} are the person's other shifts (any shift whose id is in {@code ignore} is skipped) and
     * {@code leaves} their approved leave.
     */
    public static List<String> clashes(LocalDate day, LocalDateTime start, LocalDateTime end, Collection<RosterShift> others,
                                       Collection<LeaveRequest> leaves, Duration minRest, Set<Long> ignore) {
        List<String> out = new ArrayList<>();
        for (LeaveRequest l : leaves) {
            if (!day.isBefore(l.getStartDate()) && !day.isAfter(l.getEndDate())) {
                out.add("On approved " + label(l.getLeaveType() == null ? "" : l.getLeaveType().name()) + "leave from "
                        + DAY.format(l.getStartDate()) + " to " + DAY.format(l.getEndDate()));
            }
        }
        List<RosterShift> sorted = new ArrayList<>(others);
        sorted.sort(Comparator.comparing(RosterShift::getStartsAt));
        for (RosterShift o : sorted) {
            if (o.getId() != null && ignore.contains(o.getId())) continue;
            String name = o.getShiftType().getName() + " shift on " + DAY.format(o.getShiftDate()) + " ("
                    + TIME.format(o.getStartsAt()) + "–" + TIME.format(o.getEndsAt()) + ")";
            if (o.getStartsAt().isBefore(end) && o.getEndsAt().isAfter(start)) {
                out.add("Overlaps the " + name);
            } else if (!o.getEndsAt().isAfter(start)) {
                Duration gap = Duration.between(o.getEndsAt(), start);
                if (gap.compareTo(minRest) < 0) out.add(rest(gap) + " after the " + name);
            } else {
                Duration gap = Duration.between(end, o.getStartsAt());
                if (gap.compareTo(minRest) < 0) out.add(rest(gap) + " before the " + name);
            }
        }
        return out;
    }

    public static List<String> clashes(RosterShift s, Collection<RosterShift> others, Collection<LeaveRequest> leaves, Duration minRest) {
        Set<Long> ignore = s.getId() == null ? Set.of() : Set.of(s.getId());
        return clashes(s.getShiftDate(), s.getStartsAt(), s.getEndsAt(), others, leaves, minRest, ignore);
    }

    /**
     * Compares a shift with the attendance record of its day ({@code record} may be null). Clock times are read in
     * {@code zone}, the institution's time zone.
     */
    public static ShiftAttendance compare(RosterShift s, AttendanceRecord record, boolean onLeave, LocalDateTime now, ZoneId zone) {
        StaffProfile p = s.getStaffProfile();
        String name = p.getUser().getFirstName() + " " + p.getUser().getLastName();
        LocalDateTime in = record == null ? null : LocalDateTime.ofInstant(record.getClockIn(), zone);
        LocalDateTime out = record == null || record.getClockOut() == null ? null : LocalDateTime.ofInstant(record.getClockOut(), zone);
        String status;
        int late = 0, early = 0, extra = 0;
        if (in == null) {
            if (now.isBefore(s.getStartsAt())) status = "UPCOMING";
            else if (onLeave) status = "ON_LEAVE";
            else if (now.isBefore(s.getEndsAt())) status = "IN_PROGRESS";
            else status = "ABSENT";
        } else {
            late = positiveMinutes(s.getStartsAt(), in);
            status = late > LATE_GRACE_MINUTES ? "LATE" : "ON_TIME";
            if (out != null) {
                early = positiveMinutes(out, s.getEndsAt());
                extra = positiveMinutes(s.getEndsAt(), out);
            }
        }
        return new ShiftAttendance(s.getId(), p.getId(), name, p.getStaffNumber(), s.getShiftType().getName(), s.getShiftDate(),
                s.getStartsAt(), s.getEndsAt(), status, in, out, late, early, extra);
    }

    private static int positiveMinutes(LocalDateTime from, LocalDateTime to) {
        long m = Duration.between(from, to).toMinutes();
        return m > 0 ? (int) m : 0;
    }

    private static String rest(Duration gap) {
        return gap.isZero() ? "No rest" : "Only " + hoursLabel(gap) + " rest";
    }

    static String hoursLabel(Duration d) {
        long minutes = d.toMinutes();
        if (minutes % 60 == 0) return (minutes / 60) + "h";
        return (minutes / 60) + "h " + (minutes % 60) + "m";
    }

    private static String label(String type) {
        if (type.isBlank() || type.equals("OTHER")) return "";
        return type.toLowerCase() + " ";
    }
}
