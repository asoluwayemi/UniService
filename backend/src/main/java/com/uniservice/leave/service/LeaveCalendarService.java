package com.uniservice.leave.service;

import com.uniservice.auth.entity.User;
import com.uniservice.leave.dto.LeaveCalendarDtos.*;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.service.OrgUnitService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Month view of who is away. Heads see the subtree of every unit they head (the same rule as
 * STAFF_READ_SUBTREE / ORG_READ_SUBTREE), HR sees the whole university, and every staff member
 * sees their own unit with names and dates only.
 */
@Service
@RequiredArgsConstructor
public class LeaveCalendarService {
    static final int MAX_DAYS = 62;
    static final int DEFAULT_CLASH_PERCENT = 30;

    private final LeaveRequestRepository leave;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitService orgUnits;

    @Transactional(readOnly = true)
    public CalendarView team(User caller, Query query) {
        Set<Long> allowed = orgUnits.descendantOrgUnitIdsForHeadedUnits(caller);
        if (allowed.isEmpty()) throw new AccessDeniedException("Only heads of a unit, department or faculty can see a team leave calendar");
        return build(Scope.TEAM, allowed, query, true);
    }

    @Transactional(readOnly = true)
    public CalendarView university(Query query) {
        Set<Long> allowed = new HashSet<>();
        orgUnits.listAll().stream().filter(u -> u.getStatus() == OrgUnitStatus.ACTIVE).forEach(u -> allowed.add(u.getId()));
        return build(Scope.UNIVERSITY, allowed, query, true);
    }

    @Transactional(readOnly = true)
    public CalendarView myUnit(User caller, LocalDate from, LocalDate to) {
        OrgUnit unit = staffProfiles.findByUser(caller).map(StaffProfile::getOrgUnit).orElse(null);
        Query query = new Query(from, to, null, null, false, DEFAULT_CLASH_PERCENT);
        if (unit == null) return build(Scope.MY_UNIT, Set.of(), query, false);
        return build(Scope.MY_UNIT, Set.of(unit.getId()), query, false);
    }

    private CalendarView build(Scope scope, Set<Long> allowed, Query q, boolean detailed) {
        LocalDate from = q.from(), to = q.to();
        if (from == null || to == null) throw new IllegalArgumentException("Choose a start and end date");
        if (to.isBefore(from)) throw new IllegalArgumentException("The end date must not be before the start date");
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) throw new IllegalArgumentException("Show at most " + MAX_DAYS + " days at a time");
        int clashPercent = q.clashPercent() <= 0 || q.clashPercent() > 100 ? DEFAULT_CLASH_PERCENT : q.clashPercent();

        Set<Long> scopeIds = allowed;
        String unitName = null;
        if (q.unitId() != null) {
            if (!allowed.contains(q.unitId())) throw new AccessDeniedException("You cannot see this unit's leave calendar");
            OrgUnit unit = orgUnits.getById(q.unitId());
            unitName = unit.getName();
            scopeIds = new HashSet<>(orgUnits.descendantOrgUnitIds(unit));
            scopeIds.retainAll(allowed);
        }
        final Set<Long> ids = scopeIds;

        Map<Long, Integer> headcount = new HashMap<>();
        Map<Long, String> unitNames = new HashMap<>();
        int staffCount = 0;
        for (StaffProfile p : staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)) {
            if (p.getOrgUnit() == null || !ids.contains(p.getOrgUnit().getId())) continue;
            headcount.merge(p.getOrgUnit().getId(), 1, Integer::sum);
            unitNames.put(p.getOrgUnit().getId(), p.getOrgUnit().getName());
            staffCount++;
        }

        List<LeaveStatus> statuses = detailed && q.includePending() ? List.of(LeaveStatus.APPROVED, LeaveStatus.PENDING) : List.of(LeaveStatus.APPROVED);
        List<LeaveRequest> found = leave.findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(statuses, to, from).stream()
                .filter(r -> r.getStaffProfile().getOrgUnit() != null && ids.contains(r.getStaffProfile().getOrgUnit().getId()))
                .filter(r -> !detailed || q.leaveType() == null || r.getLeaveType() == q.leaveType())
                .sorted(Comparator.comparing(LeaveRequest::getStartDate))
                .toList();

        List<Entry> entries = found.stream().map(r -> {
            var p = r.getStaffProfile();
            var u = p.getUser();
            return new Entry(r.getId(), p.getId(), u.getFirstName() + " " + u.getLastName(), p.getOrgUnit().getId(),
                    p.getOrgUnit().getName(), detailed ? r.getLeaveType() : null, r.getStartDate(), r.getEndDate(), r.getStatus());
        }).toList();

        List<Day> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            Set<Long> approved = new HashSet<>(), pending = new HashSet<>();
            Map<Long, Set<Long>> awayByUnit = new HashMap<>();
            for (LeaveRequest r : found) {
                if (d.isBefore(r.getStartDate()) || d.isAfter(r.getEndDate())) continue;
                Long staffId = r.getStaffProfile().getId();
                (r.getStatus() == LeaveStatus.APPROVED ? approved : pending).add(staffId);
                awayByUnit.computeIfAbsent(r.getStaffProfile().getOrgUnit().getId(), k -> new HashSet<>()).add(staffId);
            }
            pending.removeAll(approved);
            List<ClashUnit> clashes = new ArrayList<>();
            for (var e : awayByUnit.entrySet()) {
                int size = headcount.getOrDefault(e.getKey(), 0);
                int away = e.getValue().size();
                if (size > 0 && away * 100.0 / size > clashPercent) {
                    clashes.add(new ClashUnit(e.getKey(), unitNames.get(e.getKey()), away, size));
                }
            }
            clashes.sort(Comparator.comparing(ClashUnit::unitName, Comparator.nullsLast(Comparator.naturalOrder())));
            days.add(new Day(d, approved.size(), pending.size(), !clashes.isEmpty(), clashes));
        }

        List<UnitOption> units = orgUnits.listAll().stream()
                .filter(u -> allowed.contains(u.getId()))
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name))
                .toList();

        return new CalendarView(scope, from, to, q.unitId(), unitName, staffCount, clashPercent,
                detailed && q.includePending(), units, entries, days);
    }
}
