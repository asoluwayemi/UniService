package com.uniservice.teaching.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;

/** Read-only look-ups of staff records that teaching needs, kept here so the staff module's repository stays as it is. */
public interface TeachingStaffRepository extends Repository<StaffProfile, Long> {
    List<StaffProfile> findByOrgUnitInAndCategoryAndEmploymentStatusIn(Collection<OrgUnit> units, StaffCategory category,
                                                                      Collection<EmploymentStatus> statuses);
}
