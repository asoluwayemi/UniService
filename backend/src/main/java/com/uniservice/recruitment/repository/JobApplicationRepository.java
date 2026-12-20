package com.uniservice.recruitment.repository;

import com.uniservice.recruitment.entity.ApplicationStatus;
import com.uniservice.recruitment.entity.JobApplication;
import com.uniservice.recruitment.entity.JobVacancy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {
    List<JobApplication> findByVacancyOrderByCreatedAtDesc(JobVacancy vacancy);
    long countByVacancy(JobVacancy vacancy);
    long countByVacancyAndStatus(JobVacancy vacancy, ApplicationStatus status);
    boolean existsByVacancyAndEmailIgnoreCase(JobVacancy vacancy, String email);
}
