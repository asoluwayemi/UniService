package com.uniservice.separation.repository;

import com.uniservice.separation.entity.SeparationRequest;
import com.uniservice.separation.entity.SeparationStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SeparationRequestRepository extends JpaRepository<SeparationRequest, Long> {
    List<SeparationRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<SeparationRequest> findAllByOrderByCreatedAtDesc();
    List<SeparationRequest> findByStatusOrderByCreatedAtDesc(SeparationStatus status);
    long countByStatus(SeparationStatus status);
    boolean existsByStaffProfileAndStatusIn(StaffProfile staffProfile, Collection<SeparationStatus> statuses);
}
