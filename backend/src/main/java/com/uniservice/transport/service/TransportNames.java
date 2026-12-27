package com.uniservice.transport.service;

import com.uniservice.auth.entity.User;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.transport.entity.Driver;
import com.uniservice.transport.entity.Vehicle;

/** How people and vehicles are named in transport messages and screens. */
final class TransportNames {
    private TransportNames() {}

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : displayName(s.getUser());
    }

    static String driverName(Driver d) { return staffName(d.getStaffProfile()); }

    static String label(Vehicle v) { return v.getPlateNumber() + " · " + v.getMake() + " " + v.getModel(); }

    static String unitName(StaffProfile s) { return s.getOrgUnit() == null ? null : s.getOrgUnit().getName(); }

    static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
