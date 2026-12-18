package com.uniservice.recruitment.dto;

import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.*;

import java.time.LocalDate;

public record VacancyRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 4000) String description,
        @Size(max = 4000) String requirements,
        Long orgUnitId,
        @NotNull StaffCategory category,
        @NotNull EmploymentType employmentType,
        @Min(1) @Max(1000) int positions,
        LocalDate closingDate,
        Long establishmentPostId) {
}
