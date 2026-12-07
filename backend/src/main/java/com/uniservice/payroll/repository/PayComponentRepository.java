package com.uniservice.payroll.repository;

import com.uniservice.payroll.entity.PayComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PayComponentRepository extends JpaRepository<PayComponent, Long> {
    List<PayComponent> findAllByOrderByComponentTypeAscNameAsc();
    List<PayComponent> findByActiveTrueOrderByIdAsc();
    boolean existsByNameIgnoreCase(String name);
}
