package com.uniservice.benefits.repository;

import com.uniservice.benefits.entity.BenefitEnrollment;
import com.uniservice.benefits.entity.BenefitPlan;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BenefitEnrollmentRepository extends JpaRepository<BenefitEnrollment, Long> {
    List<BenefitEnrollment> findByPlanOrderByStartDateDesc(BenefitPlan plan);
    List<BenefitEnrollment> findByStaffProfileOrderByStartDateDesc(StaffProfile staffProfile);
    List<BenefitEnrollment> findByPlanAndStaffProfile(BenefitPlan plan, StaffProfile staffProfile);
}
