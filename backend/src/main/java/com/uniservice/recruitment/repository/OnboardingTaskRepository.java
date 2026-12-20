package com.uniservice.recruitment.repository;

import com.uniservice.recruitment.entity.OnboardingTask;
import com.uniservice.recruitment.entity.OnboardingTaskStatus;
import com.uniservice.staff.entity.StaffProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OnboardingTaskRepository extends JpaRepository<OnboardingTask, Long> {
    List<OnboardingTask> findByStaffProfileOrderByIdAsc(StaffProfile staffProfile);
    List<OnboardingTask> findByStatusOrderByStaffProfileIdAscIdAsc(OnboardingTaskStatus status);
}
