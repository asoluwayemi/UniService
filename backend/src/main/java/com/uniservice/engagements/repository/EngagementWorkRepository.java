package com.uniservice.engagements.repository;

import com.uniservice.engagements.entity.Engagement;
import com.uniservice.engagements.entity.EngagementWork;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EngagementWorkRepository extends JpaRepository<EngagementWork, Long> {

    Optional<EngagementWork> findByEngagementAndPeriod(Engagement engagement, String period);

    List<EngagementWork> findByPeriod(String period);
}
