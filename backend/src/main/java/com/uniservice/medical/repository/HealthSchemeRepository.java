package com.uniservice.medical.repository;

import com.uniservice.medical.entity.HealthScheme;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HealthSchemeRepository extends JpaRepository<HealthScheme, Long> {
    List<HealthScheme> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
}
