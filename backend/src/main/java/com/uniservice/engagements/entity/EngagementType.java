package com.uniservice.engagements.entity;

import com.uniservice.staff.entity.EmploymentType;

/** The kinds of temporary engagement, and the employment type each puts on the person's staff record. */
public enum EngagementType {
    CASUAL("Casual (daily-paid)", EmploymentType.CONTRACT),
    FIXED_TERM("Fixed-term contract", EmploymentType.CONTRACT),
    VISITING("Visiting / adjunct", EmploymentType.ADJUNCT),
    CONSULTANT("Consultant", EmploymentType.CONTRACT);

    private final String label;
    private final EmploymentType employmentType;

    EngagementType(String label, EmploymentType employmentType) {
        this.label = label;
        this.employmentType = employmentType;
    }

    public String label() { return label; }

    public EmploymentType employmentType() { return employmentType; }
}
