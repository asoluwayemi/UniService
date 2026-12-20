package com.uniservice.overtime.entity;

public enum OvertimeStatus {
    /** Waiting for the head of unit. */
    PENDING,
    /** Approved and waiting for the next payroll run. */
    APPROVED,
    /** Paid in a finalized payroll run. */
    PAID,
    REJECTED,
    WITHDRAWN
}
