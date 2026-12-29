package com.uniservice.engagements.entity;

/** How an engagement is paid: a rate per day worked, a fixed monthly amount, or a rate per session (lecture, clinic). */
public enum PayBasis {
    DAILY("per day"),
    MONTHLY("per month"),
    PER_SESSION("per session");

    private final String label;

    PayBasis(String label) { this.label = label; }

    public String label() { return label; }

    /** Whether pay depends on days or sessions entered for the month. */
    public boolean countsUnits() { return this != MONTHLY; }
}
