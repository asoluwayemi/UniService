package com.uniservice.medical.repository;

import com.uniservice.medical.entity.HealthInsuranceEnrolment;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HealthInsuranceEnrolmentRepository extends JpaRepository<HealthInsuranceEnrolment, Long> {
    Optional<HealthInsuranceEnrolment> findByStaffProfile(StaffProfile staffProfile);
}
