package com.uniservice.establishment.dto;

import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.*;

import java.util.List;

public final class EstablishmentDtos {
    private EstablishmentDtos() {}

    /**
     * One approved post. {@code inRecruitment} is the unfilled positions of open vacancies raised against it;
     * {@code free} is what is left to recruit for (never below zero); {@code over} is how many staff are above the approved number.
     */
    public record PostRow(Long id, Long orgUnitId, String orgUnitName, StaffCategory category, String designation,
                          Integer gradeLevel, int approved, int filled, int inRecruitment, int free, int over, String notes) {}

    public record UnitSummary(Long orgUnitId, String orgUnitName, int approved, int filled, int inRecruitment, int free,
                              int postsOver, int notOnEstablishment) {}

    /** Active staff in a unit that has an establishment, whose designation matches none of its posts. */
    public record UnplacedStaff(Long staffProfileId, String staffName, String staffNumber, String designation,
                                Long orgUnitId, String orgUnitName) {}

    public record Totals(int approved, int filled, int inRecruitment, int free, int postsOver, int notOnEstablishment) {}

    public record Overview(Totals totals, List<UnitSummary> units, List<PostRow> posts, List<UnplacedStaff> notOnEstablishment) {}

    public record PostHolder(Long staffProfileId, String staffName, String staffNumber, EmploymentType employmentType) {}

    public record PostRequest(
            @NotNull Long orgUnitId,
            @NotNull StaffCategory category,
            @NotBlank @Size(max = 150) String designation,
            @Min(1) @Max(20) Integer gradeLevel,
            @Min(0) @Max(10000) int approvedCount,
            @Size(max = 1000) String notes) {}
}
