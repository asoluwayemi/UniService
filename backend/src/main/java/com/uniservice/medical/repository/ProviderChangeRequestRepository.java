package com.uniservice.medical.repository;

import com.uniservice.medical.entity.HealthInsuranceEnrolment;
import com.uniservice.medical.entity.ProviderChangeRequest;
import com.uniservice.medical.entity.ProviderChangeStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProviderChangeRequestRepository extends JpaRepository<ProviderChangeRequest, Long> {
    List<ProviderChangeRequest> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<ProviderChangeRequest> findByStatusOrderByCreatedAtAsc(ProviderChangeStatus status);
    boolean existsByEnrolmentAndStatus(HealthInsuranceEnrolment enrolment, ProviderChangeStatus status);
    long countByStatus(ProviderChangeStatus status);
}
