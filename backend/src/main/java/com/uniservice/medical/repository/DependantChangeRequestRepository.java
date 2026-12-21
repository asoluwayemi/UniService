package com.uniservice.medical.repository;

import com.uniservice.medical.entity.DependantChangeRequest;
import com.uniservice.medical.entity.DependantChangeStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DependantChangeRequestRepository extends JpaRepository<DependantChangeRequest, Long> {
    List<DependantChangeRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<DependantChangeRequest> findByStatusOrderByCreatedAtAsc(DependantChangeStatus status);
    long countByStatus(DependantChangeStatus status);
}
