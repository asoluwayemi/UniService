package com.uniservice.loans.repository;

import com.uniservice.loans.entity.StandingDeduction;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StandingDeductionRepository extends JpaRepository<StandingDeduction, Long> {
    List<StandingDeduction> findByStaffProfileOrderByStartPeriodDesc(StaffProfile staffProfile);
    List<StandingDeduction> findAllByOrderByStartPeriodDesc();
}
