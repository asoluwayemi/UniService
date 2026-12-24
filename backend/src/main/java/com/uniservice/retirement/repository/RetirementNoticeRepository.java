package com.uniservice.retirement.repository;

import com.uniservice.retirement.entity.RetirementNotice;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface RetirementNoticeRepository extends JpaRepository<RetirementNotice, Long> {
    boolean existsByStaffProfileAndRetirementDateAndMonthsBefore(StaffProfile staffProfile, LocalDate retirementDate, int monthsBefore);
    List<RetirementNotice> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
}
