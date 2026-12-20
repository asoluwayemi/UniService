package com.uniservice.recruitment.dto;

import com.uniservice.recruitment.entity.OnboardingTaskStatus;

import java.time.Instant;
import java.time.LocalDate;

public record OnboardingTaskResponse(
        Long id, Long staffProfileId, String staffName, String staffNumber,
        String title, String description, LocalDate dueDate,
        OnboardingTaskStatus status, Instant completedAt, String completedBy) {
}
