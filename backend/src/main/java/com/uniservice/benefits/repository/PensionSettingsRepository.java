package com.uniservice.benefits.repository;

import com.uniservice.benefits.entity.PensionSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PensionSettingsRepository extends JpaRepository<PensionSettings, Long> {
    Optional<PensionSettings> findFirstByOrderByIdAsc();
}
