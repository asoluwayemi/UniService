package com.uniservice.separation.entity;

public enum SeparationType {
    RESIGNATION, RETIREMENT, TERMINATION, CONTRACT_END, DECEASED;

    /** Types a staff member may submit for themselves; the rest are HR-initiated. */
    public boolean isSelfService() {
        return this == RESIGNATION || this == RETIREMENT;
    }
}
