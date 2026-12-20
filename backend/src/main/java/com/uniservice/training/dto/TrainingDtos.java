package com.uniservice.training.dto;

import com.uniservice.training.entity.EnrollmentStatus;
import com.uniservice.training.entity.ProgramStatus;
import com.uniservice.training.entity.TrainingType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TrainingDtos {
    private TrainingDtos() {}

    public record ProgramRequest(
            @NotBlank @Size(max = 200) String title, @NotNull TrainingType trainingType, @Size(max = 200) String provider,
            @Size(max = 2000) String description, @Size(max = 200) String location,
            @NotNull LocalDate startDate, @NotNull LocalDate endDate,
            @NotNull @Min(1) @Max(2000) Integer durationHours, @Min(1) Integer capacity,
            @DecimalMin("0") BigDecimal costPerParticipant) {}

    public record EnrollmentRequest(@Size(max = 1000) String justification) {}

    public record NominateRequest(@NotEmpty List<@NotNull Long> staffProfileIds) {}

    public record ReviewRequest(@Size(max = 1000) String comment) {}

    public record AttendanceRequest(boolean attended, @Size(max = 100) String certificateNumber) {}

    public record FeedbackRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 2000) String feedback) {}

    public record ProgramResponse(
            Long id, String title, TrainingType trainingType, String provider, String description, String location,
            LocalDate startDate, LocalDate endDate, Integer durationHours, Integer capacity, BigDecimal costPerParticipant,
            ProgramStatus status, long seatsTaken, long pendingRequests, long attended, Double averageRating) {}

    public record EnrollmentResponse(
            Long id, Long programId, String programTitle, TrainingType trainingType, String provider,
            LocalDate startDate, LocalDate endDate, Integer durationHours, ProgramStatus programStatus,
            Long staffProfileId, String staffName, String staffNumber, String orgUnitName,
            EnrollmentStatus status, boolean nominatedByHr, String justification, Instant requestedAt,
            String reviewedBy, Instant reviewedAt, String reviewComment, String certificateNumber,
            Integer rating, String feedback) {}

    /** A staff member's completed training: what was attended and the total hours. */
    public record TrainingHistoryResponse(int programsAttended, int totalHours, List<EnrollmentResponse> enrollments) {}
}
