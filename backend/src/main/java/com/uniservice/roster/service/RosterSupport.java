package com.uniservice.roster.service;

import com.uniservice.auth.entity.User;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.roster.dto.RosterDtos.*;
import com.uniservice.roster.entity.Roster;
import com.uniservice.roster.entity.RosterShift;
import com.uniservice.roster.entity.ShiftType;
import com.uniservice.roster.repository.RosterShiftRepository;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Clash checks, the swap supervisor and the views shared by the roster and swap services. */
@Component
public class RosterSupport {

    public static final String MANAGE = "ROSTER_MANAGE";

    private final RosterShiftRepository shifts;
    private final LeaveRequestRepository leaves;
    private final int minRestHours;

    public RosterSupport(RosterShiftRepository shifts, LeaveRequestRepository leaves,
                         @Value("${app.roster.min-rest-hours:11}") int minRestHours) {
        this.shifts = shifts;
        this.leaves = leaves;
        this.minRestHours = minRestHours;
    }

    public int minRestHours() { return minRestHours; }

    public Duration minRest() { return Duration.ofHours(minRestHours); }

    // ---- clashes ----

    /** Clash warnings for each of these shifts, by shift id, read with two queries whatever the number of shifts. */
    public Map<Long, List<String>> warnings(Collection<RosterShift> list) {
        if (list.isEmpty()) return Map.of();
        LocalDateTime from = list.stream().map(RosterShift::getStartsAt).min(Comparator.naturalOrder()).orElseThrow().minus(minRest());
        LocalDateTime to = list.stream().map(RosterShift::getEndsAt).max(Comparator.naturalOrder()).orElseThrow().plus(minRest());
        Set<StaffProfile> staff = new HashSet<>();
        list.forEach(s -> staff.add(s.getStaffProfile()));
        Map<Long, List<RosterShift>> byStaff = new HashMap<>();
        for (RosterShift s : shifts.findTouching(staff, from, to)) {
            byStaff.computeIfAbsent(s.getStaffProfile().getId(), k -> new ArrayList<>()).add(s);
        }
        Map<Long, List<LeaveRequest>> leaveByStaff = new HashMap<>();
        for (LeaveRequest l : leaves.findByStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                LeaveStatus.APPROVED, to.toLocalDate(), from.toLocalDate())) {
            leaveByStaff.computeIfAbsent(l.getStaffProfile().getId(), k -> new ArrayList<>()).add(l);
        }
        Map<Long, List<String>> out = new HashMap<>();
        for (RosterShift s : list) {
            Long staffId = s.getStaffProfile().getId();
            out.put(s.getId(), RosterRules.clashes(s, byStaff.getOrDefault(staffId, List.of()),
                    leaveByStaff.getOrDefault(staffId, List.of()), minRest()));
        }
        return out;
    }

    /** Clashes {@code staff} would have working {@code shift}, leaving out the shifts in {@code ignore} (those moving away). */
    public List<String> warningsIf(StaffProfile staff, RosterShift shift, Set<Long> ignore) {
        return warningsIf(staff, shift.getShiftDate(), shift.getStartsAt(), shift.getEndsAt(), ignore);
    }

    public List<String> warningsIf(StaffProfile staff, LocalDate day, LocalDateTime start, LocalDateTime end, Set<Long> ignore) {
        List<RosterShift> others = shifts.findTouching(List.of(staff), start.minus(minRest()), end.plus(minRest()));
        List<LeaveRequest> approved = leaves.findByStaffProfileAndStatusIn(staff, List.of(LeaveStatus.APPROVED));
        return RosterRules.clashes(day, start, end, others, approved, minRest(), ignore);
    }

    // ---- who decides swaps ----

    /** The head of the roster's unit, or of the nearest unit above it, who is neither of the two people swapping. */
    public Optional<User> supervisorFor(Roster roster, Collection<User> parties) {
        Set<Long> ids = new HashSet<>();
        parties.forEach(u -> ids.add(u.getId()));
        OrgUnit unit = roster.getOrgUnit();
        while (unit != null) {
            User head = unit.getHead();
            if (head != null && !ids.contains(head.getId())) return Optional.of(head);
            unit = unit.getParent();
        }
        return Optional.empty();
    }

    public static boolean hasAuthority(User user, String authority) {
        return user.getRoles().stream().flatMap(r -> r.getPermissions().stream()).anyMatch(p -> p.getName().equals(authority));
    }

    // ---- views ----

    public static String name(User u) { return u.getFirstName() + " " + u.getLastName(); }

    public static String name(StaffProfile p) { return name(p.getUser()); }

    public static StaffOption staffOption(StaffProfile p) {
        return new StaffOption(p.getId(), name(p), p.getStaffNumber(), p.getDesignation(),
                p.getOrgUnit() == null ? null : p.getOrgUnit().getName());
    }

    public static ShiftTypeView view(ShiftType t) {
        return new ShiftTypeView(t.getId(), t.getOrgUnit().getId(), t.getOrgUnit().getName(), t.getName(), t.getCode(),
                t.getStartTime(), t.getEndTime(), t.isCrossesMidnight(), t.isActive(), RosterRules.hours(t));
    }

    public static ShiftView view(RosterShift s, List<String> warnings) {
        Roster r = s.getRoster();
        ShiftType t = s.getShiftType();
        StaffProfile p = s.getStaffProfile();
        return new ShiftView(s.getId(), r.getId(), r.getTitle(), r.getOrgUnit().getName(), t.getId(), t.getName(), t.getCode(),
                p.getId(), name(p), p.getStaffNumber(), s.getShiftDate(), s.getStartsAt(), s.getEndsAt(), s.getNote(),
                warnings == null ? List.of() : warnings);
    }

    /** "Night shift on Sat 2 Jan (22:00–06:00)" */
    public static String describe(RosterShift s) {
        return s.getShiftType().getName() + " shift on " + RosterRules.DAY.format(s.getShiftDate()) + " ("
                + RosterRules.TIME.format(s.getStartsAt()) + "–" + RosterRules.TIME.format(s.getEndsAt()) + ")";
    }

    public static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
