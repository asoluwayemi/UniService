package com.uniservice.onboarding.repository;

import com.uniservice.onboarding.entity.ChecklistStatus;
import com.uniservice.onboarding.entity.OnboardingChecklist;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OnboardingChecklistRepository extends JpaRepository<OnboardingChecklist, Long> {
    @Query("select c from OnboardingChecklist c where c.staffProfile = :profile order by c.startDate desc, c.id desc")
    List<OnboardingChecklist> findForStaff(@Param("profile") StaffProfile profile);

    @Query("select c from OnboardingChecklist c order by c.startDate desc, c.id desc")
    List<OnboardingChecklist> findAllNewestFirst();

    @Query("select count(c) from OnboardingChecklist c where c.staffProfile = :profile and c.status = :status")
    long countForStaff(@Param("profile") StaffProfile profile, @Param("status") ChecklistStatus status);

    @Query("select count(c) from OnboardingChecklist c where c.template.id = :templateId")
    long countUsingTemplate(@Param("templateId") Long templateId);
}
