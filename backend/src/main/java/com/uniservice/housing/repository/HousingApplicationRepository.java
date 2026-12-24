package com.uniservice.housing.repository;

import com.uniservice.housing.entity.ApplicationStatus;
import com.uniservice.housing.entity.HousingApplication;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HousingApplicationRepository extends JpaRepository<HousingApplication, Long> {
    List<HousingApplication> findByStatus(ApplicationStatus status);
    List<HousingApplication> findByStaffProfileOrderByAppliedOnDescIdDesc(StaffProfile staffProfile);
    Optional<HousingApplication> findFirstByStaffProfileAndStatus(StaffProfile staffProfile, ApplicationStatus status);
    long countByStatus(ApplicationStatus status);
}
