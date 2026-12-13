package com.uniservice.benefits.repository;

import com.uniservice.benefits.entity.BenefitPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BenefitPlanRepository extends JpaRepository<BenefitPlan, Long> {
    List<BenefitPlan> findAllByOrderByActiveDescNameAsc();
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
