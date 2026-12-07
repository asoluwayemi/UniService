package com.uniservice.separation.entity;

/** SUBMITTED -> APPROVED (clearance in progress) -> COMPLETED; or SUBMITTED -> REJECTED / WITHDRAWN. */
public enum SeparationStatus {
    SUBMITTED, APPROVED, COMPLETED, REJECTED, WITHDRAWN;

    public boolean isOpen() {
        return this == SUBMITTED || this == APPROVED;
    }
}
