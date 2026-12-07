package com.uniservice.recruitment.dto;

import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;

import java.time.LocalDate;

/** What an unauthenticated visitor to the careers page may see. */
public record PublicVacancyResponse(
        Long id, String title, String description, String requirements, String orgUnitName,
        StaffCategory category, EmploymentType employmentType, int positions, LocalDate closingDate) {
}
