package com.uniservice.training.repository;

import com.uniservice.training.entity.ProgramStatus;
import com.uniservice.training.entity.TrainingProgram;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface TrainingProgramRepository extends JpaRepository<TrainingProgram, Long> {
    List<TrainingProgram> findAllByOrderByStartDateDesc();
    List<TrainingProgram> findByStatusOrderByStartDateDesc(ProgramStatus status);
    List<TrainingProgram> findByStatusAndStartDateAfterOrderByStartDateAsc(ProgramStatus status, LocalDate date);
}
