package com.uniservice.reports.pack;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitType;

import java.util.*;

/**
 * Places each unit under its faculty (or college) and department, worked out once from the whole unit tree so
 * that pages of staff can be read and let go without touching the tree again.
 */
public final class UnitPlacement {

    public static final String UNASSIGNED = "Unassigned";
    public static final String NON_FACULTY = "Non-faculty units";

    /** Where a unit sits for reporting. */
    public record Place(String faculty, String department, String unit) {}

    private final Map<Long, Place> byId = new HashMap<>();
    private final Map<String, String> nameByCode = new HashMap<>();

    public UnitPlacement(Collection<OrgUnit> units) {
        Map<Long, OrgUnit> all = new HashMap<>();
        for (OrgUnit u : units) if (u.getId() != null) all.put(u.getId(), u);
        for (OrgUnit u : all.values()) {
            String faculty = null;
            String college = null;
            String department = null;
            Set<Long> seen = new HashSet<>();
            OrgUnit cur = u;
            while (cur != null && seen.add(cur.getId())) {
                OrgUnitType type = cur.getType();
                if (type == OrgUnitType.DEPARTMENT && department == null) department = cur.getName();
                if (type == OrgUnitType.FACULTY && faculty == null) faculty = cur.getName();
                if (type == OrgUnitType.COLLEGE && college == null) college = cur.getName();
                OrgUnit parent = cur.getParent();
                cur = parent == null ? null : all.getOrDefault(parent.getId(), null);
            }
            String top = faculty != null ? faculty : college != null ? college : NON_FACULTY;
            byId.put(u.getId(), new Place(top, department != null ? department : u.getName(), u.getName()));
            if (u.getCode() != null) nameByCode.put(u.getCode().toUpperCase(Locale.ROOT), u.getName());
        }
    }

    public Place of(OrgUnit unit) {
        if (unit == null) return new Place(UNASSIGNED, UNASSIGNED, UNASSIGNED);
        Place p = byId.get(unit.getId());
        return p != null ? p : new Place(NON_FACULTY, unit.getName(), unit.getName());
    }

    /** A unit's name from its code, or the code itself when no unit has it any more. */
    public String nameOfCode(String code) {
        if (code == null || code.isBlank()) return "";
        return nameByCode.getOrDefault(code.toUpperCase(Locale.ROOT), code);
    }
}
