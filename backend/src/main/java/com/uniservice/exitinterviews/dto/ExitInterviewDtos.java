package com.uniservice.exitinterviews.dto;

import com.uniservice.exitinterviews.entity.ExitInterviewStatus;
import com.uniservice.exitinterviews.entity.ExitReason;
import com.uniservice.separation.entity.SeparationType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ExitInterviewDtos {
    private ExitInterviewDtos() {}

    // ---- the leaver ----

    /** What the leaver sends. Ratings run from 1 (poor) to 5 (very good); any may be left out. */
    public record QuestionnaireRequest(
            @NotNull ExitReason mainReason,
            List<ExitReason> otherReasons,
            @Min(1) @Max(5) Integer ratingJobSatisfaction,
            @Min(1) @Max(5) Integer ratingSupervisor,
            @Min(1) @Max(5) Integer ratingPay,
            @Min(1) @Max(5) Integer ratingTraining,
            @Min(1) @Max(5) Integer ratingFacilities,
            Boolean wouldReturn,
            Boolean wouldRecommend,
            @Size(max = 4000) String comments) {}

    public record Answers(ExitReason mainReason, List<ExitReason> otherReasons, Integer ratingJobSatisfaction,
                          Integer ratingSupervisor, Integer ratingPay, Integer ratingTraining, Integer ratingFacilities,
                          Boolean wouldReturn, Boolean wouldRecommend, String comments) {}

    /** The leaver's own invitation; {@code open} says whether it can still be answered. */
    public record MyExitInterview(Long id, SeparationType separationType, LocalDate lastWorkingDay,
                                  ExitInterviewStatus status, boolean open, Instant invitedAt, Instant submittedAt,
                                  Answers answers) {}

    public record ReasonOption(ExitReason value, String label) {}

    // ---- HR ----

    public record InPersonRequest(
            @NotBlank @Size(max = 200) String interviewer,
            @NotNull LocalDate interviewDate,
            @Size(max = 4000) String notes) {}

    public record InterviewSummary(Long id, Long staffProfileId, String staffName, String staffNumber, String unitName,
                                   StaffCategory staffCategory, SeparationType separationType, LocalDate lastWorkingDay,
                                   ExitInterviewStatus status, boolean open, Instant invitedAt, Instant submittedAt,
                                   boolean heldInPerson) {}

    public record InterviewDetail(InterviewSummary summary, Answers answers, String interviewer,
                                  LocalDate interviewDate, String interviewNotes, String interviewRecordedBy,
                                  Instant interviewRecordedAt) {}

    // ---- HR: trends (totals only) ----

    public enum GroupBy { UNIT, CATEGORY, YEAR }

    public record ReasonCount(ExitReason reason, String label, long count, double percent) {}

    public record RatingAverage(String key, String label, Double average, long answered) {}

    /**
     * Totals for one group of leavers. When {@code hidden} is set, fewer than the minimum number answered the
     * questionnaire, so only the invitation and response counts are given.
     */
    public record GroupTotals(String label, long invited, long responded, double responseRate, boolean hidden,
                              List<ReasonCount> mainReasons, List<ReasonCount> allReasons,
                              List<RatingAverage> ratings, Double wouldReturnPercent, Double wouldRecommendPercent) {}

    public record Trends(GroupBy groupBy, Integer year, int minGroupSize, List<Integer> years, GroupTotals overall,
                         List<GroupTotals> groups) {}
}
