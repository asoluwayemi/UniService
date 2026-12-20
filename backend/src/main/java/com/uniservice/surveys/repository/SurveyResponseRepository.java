package com.uniservice.surveys.repository;

import com.uniservice.surveys.entity.Survey;
import com.uniservice.surveys.entity.SurveyResponse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveyResponseRepository extends JpaRepository<SurveyResponse, Long> {
    List<SurveyResponse> findBySurvey(Survey survey);
}
