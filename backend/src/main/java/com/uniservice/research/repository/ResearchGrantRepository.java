package com.uniservice.research.repository;

import com.uniservice.research.entity.GrantStatus;
import com.uniservice.research.entity.ResearchGrant;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ResearchGrantRepository extends JpaRepository<ResearchGrant, Long> {
    /** Grants this staff member recorded or is an investigator on. */
    @Query("select distinct g from ResearchGrant g left join g.investigators i where g.recordedBy = :staff or i.staffProfile = :staff")
    List<ResearchGrant> findInvolving(@Param("staff") StaffProfile staff);

    List<ResearchGrant> findByStatusIn(Collection<GrantStatus> statuses);
}
