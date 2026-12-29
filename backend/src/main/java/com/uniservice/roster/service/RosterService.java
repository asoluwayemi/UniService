package com.uniservice.roster.service;

import com.uniservice.attendance.entity.AttendanceRecord;
import com.uniservice.attendance.repository.AttendanceRecordRepository;
import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.entity.*;
import com.uniservice.roster.repository.*;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Roster managers (ROSTER_MANAGE) define a unit's shift types and build its rosters; once a roster is published its
 * staff see their shifts. Clashes are warnings, not blocks: the manager may know the leave is being cut short.
 */
@Service
@RequiredArgsConstructor
public class RosterService {

    static final List<EmploymentStatus> SERVING = List.of(EmploymentStatus.ACTIVE, EmploymentStatus.ON_LEAVE);
    /** How far back "recent shifts" (with attendance) and how far ahead "upcoming shifts" reach for staff. */
    static final int RECENT_DAYS = 14;
    static final int UPCOMING_DAYS = 60;

    private final ShiftTypeRepository shiftTypes;
    private final RosterRepository rosters;
    private final RosterShiftRepository shifts;
    private final ShiftSwapRepository swaps;
    private final RosterStaffRepository unitStaff;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository units;
    private final AttendanceRecordRepository attendance;
    private final LeaveRequestRepository leaves;
    private final NotificationService notifications;
    private final RosterSupport support;
    private final Clock clock;

    // ---- units and shift types ----

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return units.findByStatus(OrgUnitStatus.ACTIVE).stream().sorted(Comparator.comparing(OrgUnit::getName))
                .map(u -> new UnitOption(u.getId(), u.getName())).toList();
    }

    @Transactional(readOnly = true)
    public List<ShiftTypeView> shiftTypes(Long unitId) {
        return shiftTypes.findByOrgUnitOrderByStartTimeAscNameAsc(unit(unitId)).stream().map(RosterSupport::view).toList();
    }

    @Transactional
    public ShiftTypeView createShiftType(ShiftTypeInput in, User actor) {
        OrgUnit unit = unit(in.unitId());
        String code = in.code().trim().toUpperCase(Locale.ROOT);
        if (shiftTypes.existsByOrgUnitAndCodeIgnoreCase(unit, code)) {
            throw new IllegalArgumentException("This unit already has a shift with the code " + code);
        }
        ShiftType t = ShiftType.builder().orgUnit(unit).build();
        apply(t, in, code);
        t.setCreatedBy(actor.getUsername());
        t.setUpdatedBy(actor.getUsername());
        return RosterSupport.view(shiftTypes.save(t));
    }

    /**
     * Changing the times of a shift type that is already on a roster would leave those shifts with the old times, so
     * only the name and whether it is offered can change then.
     */
    @Transactional
    public ShiftTypeView updateShiftType(Long id, ShiftTypeInput in, User actor) {
        ShiftType t = shiftTypes.findById(id).orElseThrow(() -> new IllegalArgumentException("Shift type not found"));
        if (!t.getOrgUnit().getId().equals(in.unitId())) throw new IllegalArgumentException("A shift type cannot move to another unit");
        String code = in.code().trim().toUpperCase(Locale.ROOT);
        if (!t.getCode().equalsIgnoreCase(code) && shiftTypes.existsByOrgUnitAndCodeIgnoreCase(t.getOrgUnit(), code)) {
            throw new IllegalArgumentException("This unit already has a shift with the code " + code);
        }
        boolean timesChange = !t.getStartTime().equals(in.startTime()) || !t.getEndTime().equals(in.endTime())
                || t.isCrossesMidnight() != in.crossesMidnight();
        if (timesChange && shifts.existsByShiftType(t)) {
            throw new IllegalArgumentException("This shift is already on a roster, so its times cannot change. Add a new shift type instead.");
        }
        apply(t, in, code);
        t.setUpdatedBy(actor.getUsername());
        t.setUpdatedAt(Instant.now(clock));
        return RosterSupport.view(shiftTypes.save(t));
    }

    private static void apply(ShiftType t, ShiftTypeInput in, String code) {
        String problem = RosterRules.shiftTypeProblem(in.startTime(), in.endTime(), in.crossesMidnight());
        if (problem != null) throw new IllegalArgumentException(problem);
        t.setName(in.name().trim());
        t.setCode(code);
        t.setStartTime(in.startTime());
        t.setEndTime(in.endTime());
        t.setCrossesMidnight(in.crossesMidnight());
        t.setActive(in.active() == null || in.active());
    }

    // ---- rosters ----

    @Transactional(readOnly = true)
    public List<RosterSummary> rosters(Long unitId) {
        return rosters.findByOrgUnitOrderByPeriodStartDescIdDesc(unit(unitId)).stream().map(this::summary).toList();
    }

    @Transactional
    public RosterSummary create(RosterInput in, User actor) {
        checkPeriod(in.periodStart(), in.periodEnd());
        Roster r = Roster.builder().orgUnit(unit(in.unitId())).title(in.title().trim()).periodStart(in.periodStart())
                .periodEnd(in.periodEnd()).notes(RosterSupport.blankToNull(in.notes())).build();
        r.setCreatedBy(actor.getUsername());
        r.setUpdatedBy(actor.getUsername());
        return summary(rosters.save(r));
    }

    /** The period can only change while nothing is rostered outside the new one. */
    @Transactional
    public RosterSummary update(Long id, RosterInput in, User actor) {
        Roster r = roster(id);
        if (!r.getOrgUnit().getId().equals(in.unitId())) throw new IllegalArgumentException("A roster cannot move to another unit");
        checkPeriod(in.periodStart(), in.periodEnd());
        boolean outside = shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(r).stream()
                .anyMatch(s -> s.getShiftDate().isBefore(in.periodStart()) || s.getShiftDate().isAfter(in.periodEnd()));
        if (outside) throw new IllegalArgumentException("Some shifts fall outside the new dates. Remove them first.");
        r.setTitle(in.title().trim());
        r.setPeriodStart(in.periodStart());
        r.setPeriodEnd(in.periodEnd());
        r.setNotes(RosterSupport.blankToNull(in.notes()));
        r.setUpdatedBy(actor.getUsername());
        r.setUpdatedAt(Instant.now(clock));
        return summary(rosters.save(r));
    }

    @Transactional
    public void delete(Long id) {
        Roster r = roster(id);
        if (r.getStatus() != RosterStatus.DRAFT) throw new IllegalArgumentException("Only a draft roster can be deleted");
        rosters.delete(r);
    }

    @Transactional(readOnly = true)
    public RosterDetail detail(Long id) {
        Roster r = roster(id);
        List<RosterShift> list = shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(r);
        Map<Long, List<String>> warnings = support.warnings(list);
        Map<Long, StaffOption> staff = new LinkedHashMap<>();
        unitStaff.findInUnit(r.getOrgUnit(), SERVING).forEach(p -> staff.put(p.getId(), RosterSupport.staffOption(p)));
        list.forEach(s -> staff.putIfAbsent(s.getStaffProfile().getId(), RosterSupport.staffOption(s.getStaffProfile())));
        return new RosterDetail(summary(r), shiftTypes(r.getOrgUnit().getId()), List.copyOf(staff.values()),
                list.stream().map(s -> RosterSupport.view(s, warnings.get(s.getId()))).toList(), support.minRestHours());
    }

    /** The most matches the borrow-staff search returns. */
    static final int SEARCH_LIMIT = 20;

    /**
     * Serving staff from other units whose name or staff number matches {@code query} (at least two characters),
     * to borrow onto this roster. They join the grid once they have a shift on it.
     */
    @Transactional(readOnly = true)
    public List<StaffOption> searchStaff(Long rosterId, String query) {
        Roster r = roster(rosterId);
        String term = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (term.length() < 2) return List.of();
        return unitStaff.searchOutside(r.getOrgUnit(), term, SERVING, PageRequest.of(0, SEARCH_LIMIT)).stream()
                .map(RosterSupport::staffOption).toList();
    }

    /**
     * Adds shifts. Entries that cannot be added (outside the period, an inactive shift type, someone not serving, or
     * already on that shift that day) are skipped with the reason; the rest are added with their clash warnings.
     */
    @Transactional
    public AssignResult assign(Long rosterId, AssignRequest body, User actor) {
        Roster r = roster(rosterId);
        Map<Long, ShiftType> types = new HashMap<>();
        shiftTypes.findByOrgUnitOrderByStartTimeAscNameAsc(r.getOrgUnit()).forEach(t -> types.put(t.getId(), t));
        Map<Long, StaffProfile> people = new HashMap<>();
        List<RosterShift> added = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ShiftEntry e : body.entries()) {
            ShiftType t = types.get(e.shiftTypeId());
            StaffProfile p = people.computeIfAbsent(e.staffProfileId(), k -> staffProfiles.findById(k).orElse(null));
            String problem = assignProblem(r, t, p, e.date());
            if (problem == null && (!seen.add(e.staffProfileId() + "/" + e.shiftTypeId() + "/" + e.date())
                    || shifts.existsByStaffProfileAndShiftDateAndShiftType(p, e.date(), t))) {
                problem = RosterSupport.name(p) + " is already on the " + t.getName() + " shift on " + RosterRules.DAY.format(e.date());
            }
            if (problem != null) {
                skipped.add(problem);
                continue;
            }
            RosterShift s = RosterShift.builder().roster(r).shiftType(t).staffProfile(p).shiftDate(e.date())
                    .startsAt(t.startOn(e.date())).endsAt(t.endOn(e.date())).note(RosterSupport.blankToNull(e.note())).build();
            s.setCreatedBy(actor.getUsername());
            s.setUpdatedBy(actor.getUsername());
            added.add(shifts.save(s));
        }
        if (r.getStatus() == RosterStatus.PUBLISHED) {
            added.forEach(s -> notifications.notify(s.getStaffProfile().getUser(),
                    "You have been rostered for the " + RosterSupport.describe(s), "/my-shifts"));
        }
        Map<Long, List<String>> warnings = support.warnings(added);
        return new AssignResult(added.stream().map(s -> RosterSupport.view(s, warnings.get(s.getId()))).toList(), skipped);
    }

    private static String assignProblem(Roster r, ShiftType t, StaffProfile p, LocalDate day) {
        if (t == null) return "That shift type is not one of " + r.getOrgUnit().getName() + "'s";
        if (!t.isActive()) return "The " + t.getName() + " shift is no longer offered";
        if (p == null) return "Staff member not found";
        if (!SERVING.contains(p.getEmploymentStatus())) return RosterSupport.name(p) + " is not serving staff";
        if (day.isBefore(r.getPeriodStart()) || day.isAfter(r.getPeriodEnd())) {
            return RosterSupport.name(p) + ": " + RosterRules.DAY.format(day) + " is outside the roster's dates";
        }
        return null;
    }

    /** Removes a shift; anyone with a swap open on it is told the swap fell away. */
    @Transactional
    public void unassign(Long rosterId, Long shiftId, User actor) {
        Roster r = roster(rosterId);
        RosterShift s = shifts.findById(shiftId).filter(x -> x.getRoster().getId().equals(r.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Shift not found on this roster"));
        for (ShiftSwap w : swaps.findOpenFor(List.of(s), ShiftSwapService.OPEN)) {
            String msg = "The swap request for the " + RosterSupport.describe(w.getShift()) + " was closed because a roster manager changed the roster";
            notifications.notify(w.getRequester().getUser(), msg, "/my-shifts");
            notifications.notify(w.getColleague().getUser(), msg, "/my-shifts");
        }
        if (r.getStatus() == RosterStatus.PUBLISHED) {
            notifications.notify(s.getStaffProfile().getUser(), "You have been taken off the " + RosterSupport.describe(s), "/my-shifts");
        }
        shifts.delete(s);
    }

    /**
     * Copies the shifts of another roster of the same unit, moved by the gap between the two start dates (so a
     * week copied onto the next keeps each person on the same weekdays). Shifts that would fall outside this roster
     * or cannot be added are skipped.
     */
    @Transactional
    public AssignResult copyFrom(Long rosterId, Long sourceId, User actor) {
        Roster r = roster(rosterId);
        Roster source = roster(sourceId);
        if (source.getId().equals(r.getId())) throw new IllegalArgumentException("Choose another roster to copy from");
        if (!source.getOrgUnit().getId().equals(r.getOrgUnit().getId())) throw new IllegalArgumentException("Copy from a roster of the same unit");
        long offset = ChronoUnit.DAYS.between(source.getPeriodStart(), r.getPeriodStart());
        List<ShiftEntry> entries = new ArrayList<>();
        for (RosterShift s : shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(source)) {
            LocalDate day = s.getShiftDate().plusDays(offset);
            if (day.isAfter(r.getPeriodEnd())) continue;
            entries.add(new ShiftEntry(s.getStaffProfile().getId(), s.getShiftType().getId(), day, s.getNote()));
        }
        if (entries.isEmpty()) throw new IllegalArgumentException("Nothing on that roster fits these dates");
        return assign(rosterId, new AssignRequest(entries), actor);
    }

    @Transactional
    public RosterSummary publish(Long id, User actor) {
        Roster r = roster(id);
        if (r.getStatus() == RosterStatus.PUBLISHED) throw new IllegalArgumentException("This roster is already published");
        List<RosterShift> list = shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(r);
        if (list.isEmpty()) throw new IllegalArgumentException("Add some shifts before publishing");
        r.setStatus(RosterStatus.PUBLISHED);
        r.setPublishedAt(Instant.now(clock));
        r.setPublishedBy(actor.getUsername());
        r.setUpdatedBy(actor.getUsername());
        r.setUpdatedAt(Instant.now(clock));
        Map<Long, List<RosterShift>> byStaff = new LinkedHashMap<>();
        list.forEach(s -> byStaff.computeIfAbsent(s.getStaffProfile().getId(), k -> new ArrayList<>()).add(s));
        byStaff.values().forEach(mine -> notifications.notify(mine.get(0).getStaffProfile().getUser(),
                "The " + r.getTitle() + " roster is out: you have " + mine.size() + " shift" + (mine.size() == 1 ? "" : "s")
                        + " between " + RosterRules.DAY.format(r.getPeriodStart()) + " and " + RosterRules.DAY.format(r.getPeriodEnd()),
                "/my-shifts"));
        return summary(rosters.save(r));
    }

    // ---- attendance: expected vs actual ----

    @Transactional(readOnly = true)
    public List<ShiftAttendance> attendance(Long rosterId) {
        Roster r = roster(rosterId);
        return compare(shifts.findByRosterOrderByShiftDateAscStartsAtAscIdAsc(r), r.getPeriodStart(), r.getPeriodEnd());
    }

    /** Compares each shift with its day's attendance record. Read with two queries for the whole period. */
    List<ShiftAttendance> compare(List<RosterShift> list, LocalDate from, LocalDate to) {
        if (list.isEmpty()) return List.of();
        Map<String, AttendanceRecord> records = new HashMap<>();
        attendance.findByWorkDateBetween(from, to).forEach(a -> records.put(a.getStaffProfile().getId() + "/" + a.getWorkDate(), a));
        Map<Long, List<LeaveRequest>> leaveByStaff = new HashMap<>();
        leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(LeaveStatus.APPROVED, to, from)
                .forEach(l -> leaveByStaff.computeIfAbsent(l.getStaffProfile().getId(), k -> new ArrayList<>()).add(l));
        LocalDateTime now = LocalDateTime.now(clock);
        return list.stream().map(s -> {
            Long staffId = s.getStaffProfile().getId();
            boolean onLeave = leaveByStaff.getOrDefault(staffId, List.of()).stream()
                    .anyMatch(l -> !s.getShiftDate().isBefore(l.getStartDate()) && !s.getShiftDate().isAfter(l.getEndDate()));
            return RosterRules.compare(s, records.get(staffId + "/" + s.getShiftDate()), onLeave, now, clock.getZone());
        }).toList();
    }

    // ---- self service ----

    /** Upcoming published shifts with their clashes, and the last fortnight's shifts against attendance. */
    @Transactional(readOnly = true)
    public MyShifts mine(User user, List<SwapView> swapViews) {
        Optional<StaffProfile> profile = staffProfiles.findByUser(user);
        if (profile.isEmpty()) return new MyShifts(false, null, List.of(), List.of(), List.of());
        StaffProfile p = profile.get();
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        List<RosterShift> recent = shifts.findForStaff(p, RosterStatus.PUBLISHED, today.minusDays(RECENT_DAYS).atStartOfDay(), now);
        List<RosterShift> upcoming = shifts.findForStaff(p, RosterStatus.PUBLISHED, now, today.plusDays(UPCOMING_DAYS).atStartOfDay())
                .stream().filter(s -> s.getStartsAt().isAfter(now)).toList();
        Map<Long, List<String>> warnings = support.warnings(upcoming);
        List<ShiftAttendance> past = new ArrayList<>(compare(recent, today.minusDays(RECENT_DAYS), today));
        Collections.reverse(past);
        return new MyShifts(true, p.getId(), upcoming.stream().map(s -> RosterSupport.view(s, warnings.get(s.getId()))).toList(), past, swapViews);
    }

    /** Published shifts starting within {@code days} days, soonest first: for the dashboard. */
    @Transactional(readOnly = true)
    public List<RosterShift> upcomingFor(StaffProfile p, int days) {
        LocalDateTime now = LocalDateTime.now(clock);
        return shifts.findForStaff(p, RosterStatus.PUBLISHED, now, now.plusDays(days)).stream()
                .filter(s -> s.getStartsAt().isAfter(now)).toList();
    }

    // ---- helpers ----

    private static void checkPeriod(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) throw new IllegalArgumentException("The roster must end on or after its first day");
        if (ChronoUnit.DAYS.between(start, end) + 1 > RosterRules.MAX_PERIOD_DAYS) {
            throw new IllegalArgumentException("A roster covers at most " + RosterRules.MAX_PERIOD_DAYS + " days. Make one per week or month.");
        }
    }

    private OrgUnit unit(Long id) {
        return units.findById(id).orElseThrow(() -> new IllegalArgumentException("Unit not found"));
    }

    private Roster roster(Long id) {
        return rosters.findById(id).orElseThrow(() -> new IllegalArgumentException("Roster not found"));
    }

    private RosterSummary summary(Roster r) {
        return new RosterSummary(r.getId(), r.getOrgUnit().getId(), r.getOrgUnit().getName(), r.getTitle(), r.getPeriodStart(),
                r.getPeriodEnd(), r.getStatus(), r.getNotes(), r.getId() == null ? 0 : shifts.countByRoster(r),
                r.getPublishedAt(), r.getPublishedBy());
    }
}
