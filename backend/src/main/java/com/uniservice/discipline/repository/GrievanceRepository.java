package com.uniservice.discipline.repository;

import com.uniservice.discipline.entity.Grievance;
import com.uniservice.discipline.entity.GrievanceStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GrievanceRepository extends JpaRepository<Grievance, Long> {
    List<Grievance> findAllByOrderByCreatedAtDesc();
    List<Grievance> findByStatusOrderByCreatedAtDesc(GrievanceStatus status);
    long countByStatus(GrievanceStatus status);
    List<Grievance> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
}
