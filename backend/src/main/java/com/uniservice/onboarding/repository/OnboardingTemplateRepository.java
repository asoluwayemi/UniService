package com.uniservice.onboarding.repository;

import com.uniservice.onboarding.entity.OnboardingTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OnboardingTemplateRepository extends JpaRepository<OnboardingTemplate, Long> {
    @Query("select t from OnboardingTemplate t order by t.active desc, lower(t.name) asc")
    List<OnboardingTemplate> findAllForList();

    @Query("select t from OnboardingTemplate t where t.active = true order by t.id asc")
    List<OnboardingTemplate> findActive();
}
