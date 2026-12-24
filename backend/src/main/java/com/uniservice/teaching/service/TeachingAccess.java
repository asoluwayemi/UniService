package com.uniservice.teaching.service;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.entity.OrgUnitType;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.teaching.dto.TeachingDtos.DepartmentOption;
import com.uniservice.teaching.dto.TeachingDtos.TeachingScope;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Who may do what in teaching. The head of a department (the head recorded on its org unit) manages that department's
 * catalogue, assignments and timetable; the dean (head of the faculty or college above) sees its load; the academic
 * planning office ({@code manager}: TEACHING_MANAGE after step-up) may do all of it for every department.
 */
@Component
@RequiredArgsConstructor
public class TeachingAccess {

    private final OrgUnitRepository orgUnits;

    public OrgUnit department(Long id) {
        OrgUnit unit = orgUnits.findById(id).orElseThrow(() -> new NoSuchElementException("Department not found"));
        if (unit.getType() != OrgUnitType.DEPARTMENT) throw new IllegalArgumentException(unit.getName() + " is not a department");
        return unit;
    }

    public boolean isHeadOf(OrgUnit unit, User user) {
        return unit.getHead() != null && user != null && unit.getHead().getId().equals(user.getId());
    }

    /** Heads of department (and the planning office) assign courses and place the timetable. */
    public void requireManage(OrgUnit department, User user, boolean manager) {
        if (manager || isHeadOf(department, user)) return;
        throw new AccessDeniedException("Only the head of " + department.getName() + " can change its teaching");
    }

    /** The head, the dean above the department, or the planning office may see its teaching and load. */
    public void requireView(OrgUnit department, User user, boolean manager) {
        if (manager || isHeadOf(department, user)) return;
        if (facultyOf(department).map(f -> isHeadOf(f, user)).orElse(false)) return;
        for (OrgUnit u = department.getParent(); u != null; u = u.getParent()) {
            if (isHeadOf(u, user)) return;
        }
        throw new AccessDeniedException("You cannot see the teaching of " + department.getName());
    }

    /** The nearest faculty or college above a unit. */
    public Optional<OrgUnit> facultyOf(OrgUnit unit) {
        for (OrgUnit u = unit.getParent(); u != null; u = u.getParent()) {
            if (u.getType() == OrgUnitType.FACULTY || u.getType() == OrgUnitType.COLLEGE) return Optional.of(u);
        }
        return Optional.empty();
    }

    /** A department and every active unit under it, where its staff may be placed. */
    public List<OrgUnit> unitTree(OrgUnit root) {
        List<OrgUnit> out = new ArrayList<>();
        Deque<OrgUnit> todo = new ArrayDeque<>(List.of(root));
        Set<Long> seen = new HashSet<>();
        while (!todo.isEmpty()) {
            OrgUnit u = todo.pop();
            if (u.getId() != null && !seen.add(u.getId())) continue;
            out.add(u);
            todo.addAll(orgUnits.findByParentAndStatus(u, OrgUnitStatus.ACTIVE));
        }
        return out;
    }

    public List<OrgUnit> activeDepartments() {
        return orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .filter(u -> u.getType() == OrgUnitType.DEPARTMENT)
                .sorted(Comparator.comparing(OrgUnit::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Ids of everyone who heads an active unit, for the head's load reduction. */
    public Set<Long> headUserIds() {
        Set<Long> out = new HashSet<>();
        for (OrgUnit u : orgUnits.findByStatus(OrgUnitStatus.ACTIVE)) if (u.getHead() != null) out.add(u.getHead().getId());
        return out;
    }

    public boolean headsAnyUnit(User user) {
        return user != null && !orgUnits.findByHeadAndStatus(user, OrgUnitStatus.ACTIVE).isEmpty();
    }

    public TeachingScope scope(User user, boolean manager) {
        List<OrgUnit> headed = orgUnits.findByHeadAndStatus(user, OrgUnitStatus.ACTIVE);
        List<DepartmentOption> departments = (manager ? activeDepartments() : headed.stream()
                .filter(u -> u.getType() == OrgUnitType.DEPARTMENT).toList()).stream()
                .map(this::option).sorted(Comparator.comparing(DepartmentOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        List<DepartmentOption> faculties = headed.stream()
                .filter(u -> u.getType() == OrgUnitType.FACULTY || u.getType() == OrgUnitType.COLLEGE)
                .map(u -> new DepartmentOption(u.getId(), u.getName(), null))
                .sorted(Comparator.comparing(DepartmentOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        return new TeachingScope(departments, faculties, manager);
    }

    public DepartmentOption option(OrgUnit d) {
        return new DepartmentOption(d.getId(), d.getName(), facultyOf(d).map(OrgUnit::getName).orElse(null));
    }
}
