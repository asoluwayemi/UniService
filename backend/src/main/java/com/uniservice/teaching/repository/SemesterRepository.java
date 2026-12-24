package com.uniservice.teaching.repository;

import com.uniservice.teaching.entity.AcademicSession;
import com.uniservice.teaching.entity.Semester;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SemesterRepository extends JpaRepository<Semester, Long> {
    List<Semester> findAllByOrderByStartDateDesc();
    List<Semester> findBySessionOrderByStartDateAsc(AcademicSession session);
    Optional<Semester> findFirstByCurrentTrue();
    boolean existsBySessionAndNameIgnoreCase(AcademicSession session, String name);
}
