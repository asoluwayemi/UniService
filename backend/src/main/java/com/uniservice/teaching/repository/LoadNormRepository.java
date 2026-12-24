package com.uniservice.teaching.repository;

import com.uniservice.teaching.entity.LoadNorm;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LoadNormRepository extends JpaRepository<LoadNorm, Long> {
    Optional<LoadNorm> findByKey(String key);
}
