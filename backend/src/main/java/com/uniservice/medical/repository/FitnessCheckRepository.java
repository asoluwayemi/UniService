package com.uniservice.medical.repository;

import com.uniservice.medical.entity.FitnessCheck;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface FitnessCheckRepository extends JpaRepository<FitnessCheck, Long> {
    List<FitnessCheck> findByStaffProfileOrderByCheckDateDescIdDesc(StaffProfile staffProfile);
    List<FitnessCheck> findByStaffProfileAndSupersededFalse(StaffProfile staffProfile);
    List<FitnessCheck> findBySupersededFalseAndNextDueDateLessThanEqualOrderByNextDueDateAsc(LocalDate horizon);
    long countBySupersededFalseAndNextDueDateLessThanEqual(LocalDate date);
    long countBySupersededFalseAndNextDueDateBefore(LocalDate date);
}
