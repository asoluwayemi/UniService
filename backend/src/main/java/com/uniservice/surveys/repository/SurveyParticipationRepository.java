package com.uniservice.surveys.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.surveys.entity.Survey;
import com.uniservice.surveys.entity.SurveyParticipation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface SurveyParticipationRepository extends JpaRepository<SurveyParticipation, Long> {
    List<SurveyParticipation> findByUser(User user);
    List<SurveyParticipation> findBySurvey(Survey survey);
    boolean existsBySurveyAndUser(Survey survey, User user);
    long countBySurvey(Survey survey);

    /** Per survey: [surveyId, people who answered]. */
    @Query("select p.survey.id, count(p) from SurveyParticipation p group by p.survey.id")
    List<Object[]> countsBySurvey();
}
