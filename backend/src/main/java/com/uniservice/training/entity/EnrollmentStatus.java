package com.uniservice.training.entity;

import java.util.List;

public enum EnrollmentStatus {
    REQUESTED, APPROVED, REJECTED, WITHDRAWN, CANCELLED, ATTENDED, NO_SHOW;

    /** Statuses that block another request by the same person for the same programme. */
    public static final List<EnrollmentStatus> ACTIVE = List.of(REQUESTED, APPROVED, ATTENDED, NO_SHOW);
    /** Statuses that occupy a seat. */
    public static final List<EnrollmentStatus> SEATED = List.of(APPROVED, ATTENDED, NO_SHOW);
}
