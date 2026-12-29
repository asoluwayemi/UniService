package com.uniservice.roster.repository;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.roster.entity.Roster;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RosterRepository extends JpaRepository<Roster, Long> {
    List<Roster> findByOrgUnitOrderByPeriodStartDescIdDesc(OrgUnit orgUnit);
}
