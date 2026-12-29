package com.uniservice.onboarding.repository;

import com.uniservice.onboarding.entity.ChecklistStatus;
import com.uniservice.onboarding.entity.OnboardingTask;
import com.uniservice.onboarding.entity.OnboardingTaskStatus;
import com.uniservice.onboarding.entity.OwnerType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface OnboardingTaskRepository extends JpaRepository<OnboardingTask, Long> {
    /** Open tasks of running checklists with one of the given owner types, soonest due first. */
    @Query("select t from OnboardingTask t where t.status = :status and t.checklist.status = :checklistStatus "
            + "and t.ownerType in :owners order by t.dueDate asc, t.id asc")
    List<OnboardingTask> findOpen(@Param("status") OnboardingTaskStatus status, @Param("checklistStatus") ChecklistStatus checklistStatus, @Param("owners") Collection<OwnerType> owners);

    @Query("select count(t) from OnboardingTask t where t.status = :status and t.checklist.status = :checklistStatus "
            + "and t.ownerType = :owner")
    long countOpen(@Param("status") OnboardingTaskStatus status, @Param("checklistStatus") ChecklistStatus checklistStatus, @Param("owner") OwnerType owner);

    @Query("select count(t) from OnboardingTask t where t.status = :status and t.checklist.status = :checklistStatus "
            + "and t.dueDate < :today")
    long countOverdue(@Param("status") OnboardingTaskStatus status, @Param("checklistStatus") ChecklistStatus checklistStatus, @Param("today") LocalDate today);
}
