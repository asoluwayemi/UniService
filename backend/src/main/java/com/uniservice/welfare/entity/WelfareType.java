package com.uniservice.welfare.entity;

/** The events the welfare scheme supports. HR sets the amount for each; OTHER is decided case by case. */
public enum WelfareType {
    BEREAVEMENT("Bereavement of a close relative"),
    WEDDING("Wedding"),
    CHILDBIRTH("Childbirth"),
    SERIOUS_ILLNESS("Serious illness"),
    OTHER("Other");

    private final String label;

    WelfareType(String label) { this.label = label; }

    public String label() { return label; }
}
