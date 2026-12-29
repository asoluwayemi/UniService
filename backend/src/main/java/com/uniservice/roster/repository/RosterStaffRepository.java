package com.uniservice.roster.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/** The staff of a unit, the people a roster is normally built from and the colleagues a shift can be swapped with. */
public interface RosterStaffRepository extends Repository<StaffProfile, Long> {
    @Query("select p from StaffProfile p where p.orgUnit = :unit and p.employmentStatus in :statuses "
            + "order by p.user.lastName, p.user.firstName, p.id")
    List<StaffProfile> findInUnit(@Param("unit") OrgUnit unit, @Param("statuses") Collection<EmploymentStatus> statuses);
}
