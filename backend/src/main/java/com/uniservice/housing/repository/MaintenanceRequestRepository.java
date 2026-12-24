package com.uniservice.housing.repository;

import com.uniservice.housing.entity.HousingAllocation;
import com.uniservice.housing.entity.MaintenanceRequest;
import com.uniservice.housing.entity.MaintenanceStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MaintenanceRequestRepository extends JpaRepository<MaintenanceRequest, Long> {
    List<MaintenanceRequest> findAllByOrderByCreatedAtDescIdDesc();
    List<MaintenanceRequest> findByAllocationStaffProfileOrderByCreatedAtDescIdDesc(StaffProfile staffProfile);
    long countByStatus(MaintenanceStatus status);
    boolean existsByAllocation(HousingAllocation allocation);
}
