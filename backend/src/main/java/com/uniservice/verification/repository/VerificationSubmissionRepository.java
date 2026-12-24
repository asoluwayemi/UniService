package com.uniservice.verification.repository;

import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.verification.entity.VerificationExercise;
import com.uniservice.verification.entity.VerificationSubmission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VerificationSubmissionRepository extends JpaRepository<VerificationSubmission, Long> {
    List<VerificationSubmission> findByExercise(VerificationExercise exercise);
    List<VerificationSubmission> findByStaffProfile(StaffProfile staffProfile);
    Optional<VerificationSubmission> findByExerciseAndStaffProfile(VerificationExercise exercise, StaffProfile staffProfile);
}
