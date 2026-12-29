package com.uniservice.attendance.service;

import com.uniservice.attendance.dto.AttendanceDtos.*;
import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.calendar.entity.PublicHoliday;
import com.uniservice.calendar.service.WorkCalendar;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
public class AttendanceService {

    /** The longest a shift can run: a record still open after this long is not treated as the current shift. */
    static final int MAX_OPEN_SHIFT_HOURS = 16;

    private final AttendanceRecordRepository records;
    private final StaffProfileRepository staffProfiles;
    private final LeaveRequestRepository leaves;
    private final WorkCalendar workCalendar;
    private final Clock clock;
    private final LocalTime workStart;

    public AttendanceService(AttendanceRecordRepository records, StaffProfileRepository staffProfiles,
                             LeaveRequestRepository leaves, WorkCalendar workCalendar, Clock clock,
                             @Value("${app.attendance.work-start:08:30}") String workStart) {
        this.records = records;
        this.staffProfiles = staffProfiles;
        this.leaves = leaves;
        this.workCalendar = workCalendar;
        this.clock = clock;
        this.workStart = LocalTime.parse(workStart);
    }

    // ---- self service ----

    @Transactional
    public AttendanceResponse clockIn(User user) {
        StaffProfile profile = profileOf(user);
        LocalDate today = LocalDate.now(clock);
        if (records.findByStaffProfileAndWorkDate(profile, today).isPresent()) {
            throw new IllegalArgumentException("You have already clocked in today");
        }
        Instant now = clock.instant();
        AttendanceRecord r = AttendanceRecord.builder().staffProfile(profile).workDate(today).clockIn(now)
                .late(isLate(now)).build();
        r.setCreatedBy(user.getUsername());
        r.setUpdatedBy(user.getUsername());
        return toResponse(records.save(r));
    }

    @Transactional
    public AttendanceResponse clockOut(User user) {
        StaffProfile profile = profileOf(user);
        AttendanceRecord r = current(profile)
                .orElseThrow(() -> new IllegalArgumentException("You have not clocked in today"));
        if (r.getClockOut() != null) {
            throw new IllegalArgumentException("You have already clocked out today");
        }
        r.setClockOut(clock.instant());
        r.setUpdatedBy(user.getUsername());
        r.setUpdatedAt(Instant.now());
        return toResponse(records.save(r));
    }

    @Transactional(readOnly = true)
    public Optional<AttendanceResponse> today(User user) {
        return current(profileOf(user)).map(this::toResponse);
    }

    /**
     * The record a clock-out closes: today's, or else yesterday's if it is still open and began less than
     * {@link #MAX_OPEN_SHIFT_HOURS} hours ago, so a night shift that started before midnight can be clocked out after
     * it. A clock-out forgotten for longer is left for HR to correct, not closed the next day by accident.
     */
    private Optional<AttendanceRecord> current(StaffProfile profile) {
        LocalDate today = LocalDate.now(clock);
        Optional<AttendanceRecord> todays = records.findByStaffProfileAndWorkDate(profile, today);
        if (todays.isPresent()) return todays;
        Instant now = clock.instant();
        return records.findByStaffProfileAndWorkDate(profile, today.minusDays(1))
                .filter(r -> r.getClockOut() == null
                        && Duration.between(r.getClockIn(), now).compareTo(Duration.ofHours(MAX_OPEN_SHIFT_HOURS)) < 0);
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> mine(User user, YearMonth month) {
        return records.findByStaffProfileAndWorkDateBetweenOrderByWorkDateDesc(
                profileOf(user), month.atDay(1), month.atEndOfMonth()).stream().map(this::toResponse).toList();
    }

    // ---- HR ----

    /** Creates or corrects a day's record on a staff member's behalf (e.g. a missed clock-in). */
    @Transactional
    public AttendanceResponse manualEntry(ManualEntryRequest request, User actor) {
        StaffProfile profile = staffProfiles.findById(request.staffProfileId())
                .orElseThrow(() -> new IllegalArgumentException("Staff profile not found"));
        if (request.workDate().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Attendance cannot be recorded for a future date");
        }
        if (request.clockOut() != null && !request.clockOut().isAfter(request.clockIn())) {
            throw new IllegalArgumentException("Clock-out must be after clock-in");
        }
        AttendanceRecord r = records.findByStaffProfileAndWorkDate(profile, request.workDate())
                .orElseGet(() -> {
                    AttendanceRecord n = AttendanceRecord.builder().staffProfile(profile).workDate(request.workDate())
                            .clockIn(request.clockIn()).build();
                    n.setCreatedBy(actor.getUsername());
                    return n;
                });
        r.setClockIn(request.clockIn());
        r.setClockOut(request.clockOut());
        r.setLate(isLate(request.clockIn()));
        r.setManualEntry(true);
        r.setNote(request.note());
        r.setUpdatedBy(actor.getUsername());
        r.setUpdatedAt(Instant.now());
        return toResponse(records.save(r));
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> daily(LocalDate date) {
        return records.findByWorkDateBetween(date, date).stream().map(this::toResponse).toList();
    }

    /**
     * Monthly summary for non-academic staff (who are expected to clock in). Each weekday up to yesterday is
     * classified as present, on approved leave, or absent. Public holidays and closures on the work calendar are not
     * working days (a closure only for the staff in its units), so nobody is marked absent on them.
     */
    @Transactional(readOnly = true)
    public AttendanceReport report(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        LocalDate last = to.isBefore(yesterday) ? to : yesterday;
        List<LocalDate> days = new ArrayList<>();
        List<PublicHoliday> listed = workCalendar.listed(from, to);
        Set<LocalDate> everyoneOff = new HashSet<>();
        for (PublicHoliday h : listed) if (h.getUnits().isEmpty()) everyoneOff.add(h.getHolidayDate());
        for (LocalDate d = from; !d.isAfter(last); d = d.plusDays(1)) {
            if (isWeekday(d) && !everyoneOff.contains(d)) days.add(d);
        }

        Map<Long, Map<LocalDate, AttendanceRecord>> byStaff = new HashMap<>();
        for (AttendanceRecord r : records.findByWorkDateBetween(from, to)) {
            byStaff.computeIfAbsent(r.getStaffProfile().getId(), k -> new HashMap<>()).put(r.getWorkDate(), r);
        }
        Map<Long, List<LeaveRequest>> leaveByStaff = new HashMap<>();
        for (LeaveRequest l : leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(LeaveStatus.APPROVED, to, from)) {
            leaveByStaff.computeIfAbsent(l.getStaffProfile().getId(), k -> new ArrayList<>()).add(l);
        }

        List<StaffAttendanceSummary> summaries = new ArrayList<>();
        List<StaffProfile> staff = staffProfiles.findByCategoryAndEmploymentStatusIn(
                StaffCategory.NON_ACADEMIC, List.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE));
        for (StaffProfile p : staff) {
            Map<LocalDate, AttendanceRecord> mine = byStaff.getOrDefault(p.getId(), Map.of());
            List<LeaveRequest> myLeaves = leaveByStaff.getOrDefault(p.getId(), List.of());
            Set<LocalDate> myDaysOff = new HashSet<>();
            for (PublicHoliday h : listed) if (WorkCalendar.appliesTo(h, p.getOrgUnit())) myDaysOff.add(h.getHolidayDate());
            int present = 0, late = 0, onLeave = 0, absent = 0, working = 0;
            for (LocalDate d : days) {
                if (p.getDateOfHire() != null && d.isBefore(p.getDateOfHire())) continue;
                if (myDaysOff.contains(d)) continue;
                working++;
                AttendanceRecord r = mine.get(d);
                if (r != null) {
                    present++;
                    if (r.isLate()) late++;
                } else if (myLeaves.stream().anyMatch(l -> !d.isBefore(l.getStartDate()) && !d.isAfter(l.getEndDate()))) {
                    onLeave++;
                } else {
                    absent++;
                }
            }
            double hours = mine.values().stream().filter(r -> r.getClockOut() != null)
                    .mapToDouble(r -> Duration.between(r.getClockIn(), r.getClockOut()).toMinutes() / 60.0).sum();
            summaries.add(new StaffAttendanceSummary(p.getId(),
                    p.getUser().getFirstName() + " " + p.getUser().getLastName(), p.getStaffNumber(),
                    working, present, late, onLeave, absent, Math.round(hours * 10) / 10.0));
        }
        summaries.sort(Comparator.comparing(StaffAttendanceSummary::staffName));
        return new AttendanceReport(month.toString(), days.size(), summaries);
    }

    // ---- helpers ----

    private boolean isLate(Instant clockIn) {
        return clockIn.atZone(clock.getZone()).toLocalTime().isAfter(workStart);
    }

    private static boolean isWeekday(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY;
    }

    private StaffProfile profileOf(User user) {
        return staffProfiles.findByUser(user)
                .orElseThrow(() -> new IllegalArgumentException("You do not have a staff profile"));
    }

    private AttendanceResponse toResponse(AttendanceRecord r) {
        User u = r.getStaffProfile().getUser();
        return new AttendanceResponse(r.getId(), r.getStaffProfile().getId(), u.getFirstName() + " " + u.getLastName(),
                r.getStaffProfile().getStaffNumber(), r.getWorkDate(), r.getClockIn(), r.getClockOut(),
                r.isLate(), r.isManualEntry(), r.getNote());
    }
}
