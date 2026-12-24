package com.uniservice.exitinterviews.entity;

/** Why someone is leaving; one is the main reason, any others may be ticked too. */
public enum ExitReason {
    PAY("Pay"),
    CAREER_GROWTH("Career growth"),
    WORKLOAD("Workload"),
    MANAGEMENT("Management"),
    WORKING_CONDITIONS("Working conditions"),
    RELOCATION("Relocation"),
    FAMILY("Family"),
    FURTHER_STUDIES("Further studies"),
    RETIREMENT("Retirement"),
    OTHER("Other");

    private final String label;

    ExitReason(String label) { this.label = label; }

    public String label() { return label; }
}
