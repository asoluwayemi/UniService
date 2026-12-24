package com.uniservice.housing.entity;

public enum UnitType {
    ONE_BEDROOM_FLAT("1-bedroom flat"),
    TWO_BEDROOM_FLAT("2-bedroom flat"),
    THREE_BEDROOM_FLAT("3-bedroom flat"),
    FOUR_BEDROOM_FLAT("4-bedroom flat"),
    DUPLEX("Duplex"),
    BOYS_QUARTERS("Boys' quarters");

    private final String label;

    UnitType(String label) { this.label = label; }

    public String label() { return label; }
}
