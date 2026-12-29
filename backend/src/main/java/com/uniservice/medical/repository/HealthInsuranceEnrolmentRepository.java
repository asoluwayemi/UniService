package com.uniservice.medical.repository;

import com.uniservice.medical.entity.HealthInsuranceEnrolment;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface HealthInsuranceEnrolmentRepository extends JpaRepository<HealthInsuranceEnrolment, Long> {
    Optional<HealthInsuranceEnrolment> findByStaffProfile(StaffProfile staffProfile);

    @Query("select e from HealthInsuranceEnrolment e order by e.startDate desc, e.id desc")
    List<HealthInsuranceEnrolment> findAllNewestFirst();
}
