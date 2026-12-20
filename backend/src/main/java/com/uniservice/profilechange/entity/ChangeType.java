package com.uniservice.profilechange.entity;

import java.util.List;

/** Record details staff can ask HR to change, and the fields each kind of request carries. */
public enum ChangeType {
    BANK_DETAILS("Bank details", List.of("bankName", "bankAccountName", "bankAccountNumber")),
    LEGAL_NAME("Legal name", List.of("firstName", "lastName")),
    DATE_OF_BIRTH("Date of birth", List.of("dateOfBirth")),
    GENDER("Gender", List.of("gender")),
    NATIONALITY("Nationality", List.of("nationality")),
    NIN("National Identification Number", List.of("nin")),
    TIN("Tax Identification Number", List.of("tin"));

    private final String label;
    private final List<String> fields;

    ChangeType(String label, List<String> fields) {
        this.label = label;
        this.fields = fields;
    }

    public String label() { return label; }

    public List<String> fields() { return fields; }
}
