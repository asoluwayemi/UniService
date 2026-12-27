package com.uniservice.feedback360.repository;

import com.uniservice.feedback360.entity.FeedbackRound;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeedbackRoundRepository extends JpaRepository<FeedbackRound, Long> {
    List<FeedbackRound> findAllByOrderByOpensOnDescIdDesc();
}
