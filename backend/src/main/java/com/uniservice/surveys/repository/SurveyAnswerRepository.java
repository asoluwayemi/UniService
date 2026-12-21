package com.uniservice.surveys.repository;

import com.uniservice.surveys.entity.Survey;
import com.uniservice.surveys.entity.SurveyAnswer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SurveyAnswerRepository extends JpaRepository<SurveyAnswer, Long> {
    List<SurveyAnswer> findByResponseSurvey(Survey survey);
}
