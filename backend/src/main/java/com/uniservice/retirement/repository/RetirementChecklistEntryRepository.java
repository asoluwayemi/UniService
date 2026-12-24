package com.uniservice.retirement.repository;

import com.uniservice.retirement.entity.ChecklistItem;
import com.uniservice.retirement.entity.RetirementChecklistEntry;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RetirementChecklistEntryRepository extends JpaRepository<RetirementChecklistEntry, Long> {
    List<RetirementChecklistEntry> findByStaffProfile(StaffProfile staffProfile);
    Optional<RetirementChecklistEntry> findByStaffProfileAndItem(StaffProfile staffProfile, ChecklistItem item);
    List<RetirementChecklistEntry> findByStaffProfileInAndDoneTrue(Collection<StaffProfile> staffProfiles);
}
