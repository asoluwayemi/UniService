package com.uniservice.overtime.repository;

import com.uniservice.overtime.entity.OvertimeSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OvertimeSettingsRepository extends JpaRepository<OvertimeSettings, Long> {
    Optional<OvertimeSettings> findFirstByOrderByIdAsc();
}
