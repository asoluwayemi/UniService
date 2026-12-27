package com.uniservice.goals.repository;

import com.uniservice.auth.entity.User;
import com.uniservice.goals.entity.GoalPlan;
import com.uniservice.goals.entity.GoalPlanStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GoalPlanRepository extends JpaRepository<GoalPlan, Long> {
    Optional<GoalPlan> findByStaffProfileAndYear(StaffProfile staffProfile, int year);
    List<GoalPlan> findByStaffProfileOrderByYearDesc(StaffProfile staffProfile);
    List<GoalPlan> findBySupervisorAndStatusInOrderByYearDescIdAsc(User supervisor, Collection<GoalPlanStatus> statuses);
}
