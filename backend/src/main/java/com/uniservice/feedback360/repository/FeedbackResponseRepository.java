package com.uniservice.feedback360.repository;

import com.uniservice.feedback360.entity.FeedbackParticipant;
import com.uniservice.feedback360.entity.FeedbackResponse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeedbackResponseRepository extends JpaRepository<FeedbackResponse, Long> {
    List<FeedbackResponse> findByParticipant(FeedbackParticipant participant);
}
