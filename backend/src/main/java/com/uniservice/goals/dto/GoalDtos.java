package com.uniservice.goals.dto;

import com.uniservice.goals.entity.GoalPlanStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class GoalDtos {
    private GoalDtos() {}

    public record GoalInput(@NotBlank @Size(max = 200) String title,
                            @Size(max = 2000) String description,
                            @NotBlank @Size(max = 1000) String measure,
                            @Min(1) @Max(100) int weight,
                            @NotNull LocalDate dueDate) {}

    public record PlanInput(@NotNull @Size(max = 8) List<@Valid GoalInput> goals) {}

    public record Decision(boolean agree, @Size(max = 2000) String comment) {}

    public record NoteInput(@NotBlank @Size(max = 2000) String note) {}

    public record GoalRating(@NotNull Long goalId, @Min(1) @Max(5) int rating) {}

    public record ScoreInput(@NotNull List<@Valid GoalRating> ratings) {}

    public record FileInfo(String fileName, long sizeBytes) {}

    public record UpdateResponse(Long id, String authorName, boolean bySupervisor, Integer percent, String note,
                                 FileInfo document, Instant createdAt) {}

    public record GoalResponse(Long id, String title, String description, String measure, int weight, LocalDate dueDate,
                               int progressPercent, Integer supervisorRating, List<UpdateResponse> updates) {}

    public record PlanResponse(Long id, int year, Long staffProfileId, String staffName, String staffNumber,
                               GoalPlanStatus status, String supervisorName, String supervisorComment,
                               Instant submittedAt, Instant agreedAt,
                               String midYearStaffNote, Instant midYearStaffAt,
                               String midYearSupervisorNote, Instant midYearSupervisorAt,
                               BigDecimal finalScore, Instant scoredAt, Instant carriedToAppraisalAt,
                               int totalWeight, List<GoalResponse> goals,
                               boolean viewerIsOwner, boolean viewerIsSupervisor) {}

    /** The read-only goals section of an appraisal form; {@code plan} is null when no goals were agreed that year. */
    public record AppraisalGoals(PlanResponse plan, BigDecimal appraisalGoalScore) {}
}
