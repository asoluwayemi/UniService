package com.uniservice.roster.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

/**
 * The staff of a unit, the people a roster is normally built from and the colleagues a shift can be swapped with;
 * and a search across all units for staff borrowed from elsewhere.
 */
public interface RosterStaffRepository extends Repository<StaffProfile, Long> {
    @Query("select p from StaffProfile p where p.orgUnit = :unit and p.employmentStatus in :statuses "
            + "order by p.user.lastName, p.user.firstName, p.id")
    List<StaffProfile> findInUnit(@Param("unit") OrgUnit unit, @Param("statuses") Collection<EmploymentStatus> statuses);

    /** Serving staff whose name or staff number contains {@code term} (lower case), outside {@code unit}. */
    @Query("select p from StaffProfile p where p.employmentStatus in :statuses and (p.orgUnit is null or p.orgUnit <> :unit) "
            + "and (lower(concat(p.user.firstName, ' ', p.user.lastName)) like concat('%', :term, '%') "
            + "or lower(concat(p.user.lastName, ' ', p.user.firstName)) like concat('%', :term, '%') "
            + "or lower(p.staffNumber) like concat('%', :term, '%')) "
            + "order by p.user.lastName, p.user.firstName, p.id")
    List<StaffProfile> searchOutside(@Param("unit") OrgUnit unit, @Param("term") String term,
                                     @Param("statuses") Collection<EmploymentStatus> statuses, Pageable page);
}
