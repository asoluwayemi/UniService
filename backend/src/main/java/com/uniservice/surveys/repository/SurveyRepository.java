package com.uniservice.surveys.repository;

import com.uniservice.surveys.entity.Survey;
import com.uniservice.surveys.entity.SurveyStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveyRepository extends JpaRepository<Survey, Long> {
    List<Survey> findTop300ByOrderByCreatedAtDesc();
    List<Survey> findByStatusOrderByClosesOnAsc(SurveyStatus status);
}
