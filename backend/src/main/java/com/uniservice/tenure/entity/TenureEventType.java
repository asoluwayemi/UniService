package com.uniservice.tenure.entity;

public enum TenureEventType {
    PROBATION_SET("Probation period set"),
    PROBATION_EXTENDED("Probation extended"),
    CONFIRMED("Appointment confirmed"),
    CONTRACT_RENEWED("Contract renewed"),
    RETIREMENT_NOTICE("Retirement notice sent"),
    CONTRACT_NOTICE("Contract end notice sent"),
    PROBATION_NOTICE("Probation end reminder sent");

    private final String label;

    TenureEventType(String label) { this.label = label; }

    public String label() { return label; }
}
