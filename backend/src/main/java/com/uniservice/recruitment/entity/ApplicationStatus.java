package com.uniservice.recruitment.entity;

public enum ApplicationStatus {
    APPLIED, SHORTLISTED, INTERVIEW_SCHEDULED, OFFERED, OFFER_ACCEPTED, HIRED, REJECTED, WITHDRAWN;

    /** True once the application can no longer move forward. */
    public boolean isTerminal() {
        return this == HIRED || this == REJECTED || this == WITHDRAWN;
    }
}
