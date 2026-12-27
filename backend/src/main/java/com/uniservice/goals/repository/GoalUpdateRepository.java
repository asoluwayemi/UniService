package com.uniservice.goals.repository;

import com.uniservice.goals.entity.Goal;
import com.uniservice.goals.entity.GoalUpdate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface GoalUpdateRepository extends JpaRepository<GoalUpdate, Long> {
    List<GoalUpdate> findByGoalInOrderByCreatedAtAscIdAsc(Collection<Goal> goals);
}
