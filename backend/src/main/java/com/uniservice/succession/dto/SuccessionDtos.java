package com.uniservice.succession.dto;

import com.uniservice.succession.entity.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class SuccessionDtos {
    private SuccessionDtos() {}

    // ---- inputs ----

    public record KeyPostInput(@NotBlank @Size(max = 150) String title, Long orgUnitId, Long establishmentPostId,
                               Long incumbentStaffId, @NotNull Criticality criticality, boolean active,
                               @Size(max = 1000) String notes) {}

    public record SuccessorInput(@NotNull Long staffProfileId, @NotNull Readiness readiness, @Size(max = 1000) String notes) {}

    public record ActionInput(@NotNull ActionType type, @NotBlank @Size(max = 500) String description, Long trainingProgramId,
                              LocalDate startDate, LocalDate dueDate, @NotNull ActionStatus status) {}

    public record PoolInput(@NotBlank @Size(max = 120) String name, @Size(max = 1000) String description) {}

    public record MemberInput(@NotNull Long staffProfileId, @Size(max = 1000) String notes) {}

    // ---- responses ----

    public record StaffRef(Long id, String staffNumber, String name, String designation, String unitName, Integer gradeLevel) {}

    /** The incumbent's statutory retirement date, from the retirement rule; null when they have none. */
    public record Retirement(LocalDate date, String label, Integer monthsLeft) {}

    /**
     * Why a key post is at risk. Flags: VACANT, RETIRING_SOON (the incumbent retires within the window),
     * NO_SUCCESSOR, NO_READY_SUCCESSOR (successors are named but none is ready now).
     */
    public record Risk(String level, List<String> flags, int readyNow, int successorCount) {}

    public record ActionResponse(Long id, ActionType type, String description, Long trainingProgramId, String trainingProgramTitle,
                                 LocalDate startDate, LocalDate dueDate, ActionStatus status, boolean overdue) {}

    public record SuccessorResponse(Long id, Long keyPostId, StaffRef staff, Readiness readiness, String notes,
                                    List<ActionResponse> actions) {}

    public record KeyPostResponse(Long id, String title, Long orgUnitId, String orgUnitName, Long establishmentPostId,
                                  String establishmentLabel, Criticality criticality, boolean active, String notes,
                                  StaffRef incumbent, Retirement incumbentRetirement, Risk risk,
                                  List<SuccessorResponse> successors) {}

    public record RiskRow(Long keyPostId, String title, String orgUnitName, Criticality criticality, StaffRef incumbent,
                          Retirement incumbentRetirement, Risk risk) {}

    public record Overview(int keyPosts, int highRisk, int retiringSoon, int withoutReadySuccessor, int vacant,
                           int talentPools, int poolMembers, int windowMonths) {}

    public record MemberResponse(Long id, StaffRef staff, String notes, LocalDate addedOn) {}

    public record PoolResponse(Long id, String name, String description, List<MemberResponse> members) {}

    // ---- a successor's summary, read from training, appraisal and promotion records ----

    public record AppraisalLine(Integer year, String status, String overallGrading, String promotability) {}

    public record TrainingLine(String title, String type, LocalDate startDate, LocalDate endDate, String status) {}

    public record PromotionLine(int currentGradeLevel, int requestedGradeLevel, LocalDate eligibilityDate, String status) {}

    public record NominationLine(Long keyPostId, String keyPostTitle, Readiness readiness) {}

    public record StaffSummary(StaffRef staff, Retirement retirement, LocalDate lastPromotionDate, LocalDate promotionDueDate,
                               List<AppraisalLine> appraisals, List<TrainingLine> training, List<PromotionLine> promotions,
                               List<NominationLine> nominations, List<String> talentPools) {}

    // ---- pick lists ----

    public record Option(Long id, String label) {}

    public record Options(List<StaffRef> staff, List<Option> orgUnits, List<Option> establishmentPosts, List<Option> trainingPrograms) {}
}
