package com.uniservice.awards.dto;

import com.uniservice.awards.entity.AwardType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class AwardDtos {
    private AwardDtos() {}

    public record Milestones(List<Integer> years) {}

    public record UpdateMilestones(@NotEmpty @Size(max = 20) List<@NotNull Integer> years) {}

    /** One member of staff reaching (or having reached) one milestone; {@code awardId} is set once it is celebrated. */
    public record DueMilestone(Long staffProfileId, String staffName, String staffNumber, String designation,
                               String unitName, LocalDate serviceStartDate, int milestoneYears, LocalDate milestoneDate,
                               boolean reached, Long awardId) {}

    /** A service anniversary coming up soon; {@code milestone} says whether its year count is celebrated. */
    public record Anniversary(Long staffProfileId, String staffName, String staffNumber, String unitName, int years,
                              LocalDate date, long daysAway, boolean milestone, Long awardId) {}

    public record StaffOption(Long id, String staffName, String staffNumber, String unitName, LocalDate serviceStartDate,
                              int yearsOfService, List<Integer> awardedMilestones) {}

    public record AwardResponse(Long id, Long staffProfileId, String staffName, String staffNumber, String designation,
                                String unitName, int milestoneYears, LocalDate serviceStartDate, LocalDate milestoneDate,
                                LocalDate datePresented, AwardType awardType, String description, BigDecimal cashAmount,
                                String ceremonyName, String notes, String signatoryName, String signatoryTitle,
                                String recordedBy) {}

    public record RecordRequest(@NotNull Long staffProfileId,
                                @NotNull @Min(1) @Max(60) Integer milestoneYears,
                                @NotNull LocalDate datePresented,
                                @NotNull AwardType awardType,
                                @Size(max = 300) String description,
                                @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal cashAmount,
                                @Size(max = 200) String ceremonyName,
                                @Size(max = 1000) String notes,
                                @NotBlank @Size(max = 150) String signatoryName,
                                @NotBlank @Size(max = 150) String signatoryTitle,
                                Boolean notifyStaff) {}

    /** What a member of staff sees about their own service. Dates and counts are null when HR has no start date. */
    public record MyService(LocalDate serviceStartDate, String startDateSource, Integer years, Integer months,
                            Integer nextMilestoneYears, LocalDate nextMilestoneDate, List<AwardResponse> awards) {}
}
