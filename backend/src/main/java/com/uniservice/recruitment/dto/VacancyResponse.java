package com.uniservice.recruitment.dto;

import com.uniservice.recruitment.entity.VacancyStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;

import java.time.LocalDate;

public record VacancyResponse(
        Long id, String title, String description, String requirements,
        Long orgUnitId, String orgUnitName, StaffCategory category, EmploymentType employmentType,
        int positions, LocalDate closingDate, VacancyStatus status,
        long applicationCount, long hiredCount,
        Long establishmentPostId, String establishmentPostLabel) {
}
