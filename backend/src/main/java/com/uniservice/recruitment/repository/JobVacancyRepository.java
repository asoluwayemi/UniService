package com.uniservice.recruitment.repository;

import com.uniservice.recruitment.entity.JobVacancy;
import com.uniservice.recruitment.entity.VacancyStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobVacancyRepository extends JpaRepository<JobVacancy, Long> {
    List<JobVacancy> findAllByOrderByCreatedAtDesc();
    List<JobVacancy> findByStatusOrderByClosingDateAsc(VacancyStatus status);
    List<JobVacancy> findByEstablishmentPostIsNotNullAndStatus(VacancyStatus status);
    boolean existsByEstablishmentPost(com.uniservice.establishment.entity.EstablishmentPost post);
}
