package com.uniservice.succession.service;

import com.uniservice.auth.entity.User;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.succession.dto.SuccessionDtos.StaffRef;

/** How people are named on the succession pages. */
final class SuccessionNames {
    private SuccessionNames() {}

    static String staffName(StaffProfile s) {
        User u = s.getUser();
        if (u == null) return s.getStaffNumber();
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    static StaffRef ref(StaffProfile s) {
        if (s == null) return null;
        return new StaffRef(s.getId(), s.getStaffNumber(), staffName(s), s.getDesignation(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName(), s.getGradeLevel());
    }

    static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
