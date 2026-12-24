package com.uniservice.teaching.repository;

import com.uniservice.teaching.entity.AcademicSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AcademicSessionRepository extends JpaRepository<AcademicSession, Long> {
    List<AcademicSession> findAllByOrderByStartDateDesc();
    boolean existsByNameIgnoreCase(String name);
}
