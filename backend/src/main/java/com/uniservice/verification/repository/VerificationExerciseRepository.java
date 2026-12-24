package com.uniservice.verification.repository;

import com.uniservice.verification.entity.ExerciseStatus;
import com.uniservice.verification.entity.VerificationExercise;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerificationExerciseRepository extends JpaRepository<VerificationExercise, Long> {
    List<VerificationExercise> findTop200ByOrderByCreatedAtDesc();
    List<VerificationExercise> findByStatusOrderByClosesOnAsc(ExerciseStatus status);
}
