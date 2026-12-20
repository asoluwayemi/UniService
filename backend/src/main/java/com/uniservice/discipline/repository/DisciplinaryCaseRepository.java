package com.uniservice.discipline.repository;

import com.uniservice.discipline.entity.CaseStatus;
import com.uniservice.discipline.entity.DisciplinaryCase;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisciplinaryCaseRepository extends JpaRepository<DisciplinaryCase, Long> {
    List<DisciplinaryCase> findAllByOrderByCreatedAtDesc();
    List<DisciplinaryCase> findByStatusOrderByCreatedAtDesc(CaseStatus status);
    long countByStatus(CaseStatus status);
    List<DisciplinaryCase> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
}
