package com.uniservice.payroll.repository;

import com.uniservice.payroll.entity.SalaryScale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SalaryScaleRepository extends JpaRepository<SalaryScale, Long> {
    List<SalaryScale> findAllByOrderByGradeLevelAscGradeStepAsc();
    Optional<SalaryScale> findByGradeLevelAndGradeStep(int gradeLevel, int gradeStep);
}
