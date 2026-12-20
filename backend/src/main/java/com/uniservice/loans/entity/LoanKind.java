package com.uniservice.loans.entity;

public enum LoanKind {
    SALARY_ADVANCE("Salary advance"),
    COOPERATIVE("Cooperative loan"),
    CAR("Car loan"),
    HOUSING("Housing loan"),
    PERSONAL("Personal loan");

    private final String label;

    LoanKind(String label) { this.label = label; }

    public String label() { return label; }
}
