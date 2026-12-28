package com.uniservice.onboarding.dto;

import com.uniservice.onboarding.entity.ChecklistStatus;
import com.uniservice.onboarding.entity.OnboardingTaskStatus;
import com.uniservice.onboarding.entity.OwnerType;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class OnboardingDtos {
    private OnboardingDtos() {}

    // ---- templates ----

    public record TemplateTaskInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 1000) String description,
            @NotNull OwnerType ownerType,
            Long ownerUnitId,
            @Min(-30) @Max(365) int dueOffsetDays) {}

    public record TemplateInput(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String description,
            StaffCategory staffCategory,
            EmploymentType employmentType,
            @Size(max = 4000) String welcomeMessage,
            boolean active,
            @NotEmpty @Size(max = 60) List<@Valid TemplateTaskInput> tasks) {}

    public record LinkInput(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 1000) String url) {}

    public record TemplateTaskResponse(Long id, String title, String description, OwnerType ownerType,
                                       Long ownerUnitId, String ownerUnitName, String ownerLabel, int dueOffsetDays) {}

    /** {@code url} is set for links; documents are fetched from the download endpoint with the item's id. */
    public record PackItemResponse(Long id, String title, String url, boolean document, String fileName) {}

    public record TemplateResponse(Long id, String name, String description, StaffCategory staffCategory,
                                   EmploymentType employmentType, String welcomeMessage, boolean active,
                                   List<TemplateTaskResponse> tasks, List<PackItemResponse> pack, long timesUsed) {}

    // ---- checklists ----

    public record StartInput(@NotNull Long staffProfileId, Long templateId, @NotNull LocalDate startDate) {}

    public record AdHocTaskInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 1000) String description,
            @NotNull OwnerType ownerType,
            Long ownerUnitId,
            LocalDate dueDate) {}

    public record CompleteInput(@Size(max = 1000) String note) {}

    public record TaskResponse(Long id, Long checklistId, Long staffProfileId, String staffName, String staffNumber,
                               String title, String description, OwnerType ownerType, Long ownerUnitId,
                               String ownerLabel, LocalDate dueDate, boolean overdue, OnboardingTaskStatus status,
                               Instant completedAt, String completedBy, String completionNote, boolean canComplete) {}

    public record ChecklistSummary(Long id, Long staffProfileId, String staffName, String staffNumber,
                                   String orgUnitName, String templateName, LocalDate startDate,
                                   ChecklistStatus status, int totalTasks, int doneTasks, int overdueTasks) {}

    public record ChecklistDetail(ChecklistSummary summary, String welcomeMessage, List<TaskResponse> tasks,
                                  List<PackItemResponse> pack) {}

    public record StaffOption(Long id, String staffName, String staffNumber, StaffCategory category,
                              LocalDate dateOfHire, boolean hasActiveChecklist) {}

    public record UnitOption(Long id, String name) {}
}
