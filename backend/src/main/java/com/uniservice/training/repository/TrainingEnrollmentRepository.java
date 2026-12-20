package com.uniservice.training.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.training.entity.EnrollmentStatus;
import com.uniservice.training.entity.TrainingEnrollment;
import com.uniservice.training.entity.TrainingProgram;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TrainingEnrollmentRepository extends JpaRepository<TrainingEnrollment, Long> {
    List<TrainingEnrollment> findByProgramOrderByCreatedAtAsc(TrainingProgram program);
    List<TrainingEnrollment> findByStaffProfileOrderByCreatedAtDesc(StaffProfile staffProfile);
    List<TrainingEnrollment> findByProgramAndStatusIn(TrainingProgram program, Collection<EnrollmentStatus> statuses);
    boolean existsByProgramAndStaffProfileAndStatusIn(TrainingProgram program, StaffProfile staffProfile, Collection<EnrollmentStatus> statuses);
    long countByProgramAndStatus(TrainingProgram program, EnrollmentStatus status);
    long countByStatus(EnrollmentStatus status);
    long countByProgramAndStatusIn(TrainingProgram program, Collection<EnrollmentStatus> statuses);
}
