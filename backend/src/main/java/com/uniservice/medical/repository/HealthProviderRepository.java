package com.uniservice.medical.repository;

import com.uniservice.medical.entity.HealthProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HealthProviderRepository extends JpaRepository<HealthProvider, Long> {
    List<HealthProvider> findAllByOrderByNameAsc();
}
