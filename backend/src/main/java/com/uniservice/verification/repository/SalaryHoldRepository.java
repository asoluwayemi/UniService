package com.uniservice.verification.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.verification.entity.SalaryHold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SalaryHoldRepository extends JpaRepository<SalaryHold, Long> {
    Optional<SalaryHold> findFirstByStaffProfileAndLiftedAtIsNull(StaffProfile staffProfile);
    List<SalaryHold> findByLiftedAtIsNullOrderByPlacedAtAsc();
}
