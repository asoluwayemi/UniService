package com.uniservice.bulkmessages;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;

final class Fixtures {
    private Fixtures() {}

    static OrgUnit unit(Long id, String name, OrgUnit parent) {
        OrgUnit u = OrgUnit.builder().name(name).code("U" + id).parent(parent).build();
        u.setId(id);
        return u;
    }

    static User user(Long id, String first, String last, String email) {
        User u = User.builder().username(first.toLowerCase() + id).firstName(first).lastName(last).email(email).build();
        u.setId(id);
        u.setEnabled(true);
        return u;
    }

    static StaffProfile profile(Long id, User user, String number, StaffCategory category, OrgUnit unit, Integer grade,
                                String phone) {
        StaffProfile p = StaffProfile.builder().user(user).staffNumber(number).category(category).orgUnit(unit)
                .gradeLevel(grade).phone(phone).designation("Lecturer").employmentStatus(EmploymentStatus.ACTIVE).build();
        p.setId(id);
        return p;
    }
}
