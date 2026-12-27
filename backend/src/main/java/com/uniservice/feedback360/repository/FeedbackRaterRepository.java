package com.uniservice.feedback360.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.feedback360.entity.FeedbackRater;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeedbackRaterRepository extends JpaRepository<FeedbackRater, Long> {
    List<FeedbackRater> findByRaterAndAnsweredAtIsNull(User rater);
}
