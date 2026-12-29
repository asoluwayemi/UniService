package com.uniservice.roster.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.roster.entity.ShiftType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ShiftTypeRepository extends JpaRepository<ShiftType, Long> {
    List<ShiftType> findByOrgUnitOrderByStartTimeAscNameAsc(OrgUnit orgUnit);
    boolean existsByOrgUnitAndCodeIgnoreCase(OrgUnit orgUnit, String code);
}
