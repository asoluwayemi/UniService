package com.uniservice.staffimport.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The columns of the staff import file, in template order. Headers are matched loosely (case, spaces, aliases). */
public enum ImportColumn {
    STAFF_NUMBER("Staff number", 30, "staff_no", "staff_id", "staffnumber"),
    FIRST_NAME("First name", 100, "firstname", "given_name"),
    LAST_NAME("Last name", 100, "lastname", "surname", "family_name"),
    EMAIL("Email", 120, "email_address", "e_mail"),
    PHONE("Phone", 30, "phone_number", "telephone", "mobile"),
    GENDER("Gender", 0, "sex"),
    DATE_OF_BIRTH("Date of birth", 0, "dob", "birth_date"),
    STAFF_CATEGORY("Staff category", 0, "category"),
    EMPLOYMENT_TYPE("Employment type", 0),
    UNIT("Unit", 0, "unit_code", "unit_name", "unit_code_or_name", "department", "org_unit"),
    DESIGNATION("Designation", 150, "rank", "job_title", "position"),
    GRADE_LEVEL("Grade level", 0, "grade", "gl"),
    GRADE_STEP("Grade step", 0, "step"),
    DATE_OF_FIRST_APPOINTMENT("Date of first appointment", 0, "first_appointment", "first_appointment_date"),
    DATE_OF_HIRE("Date of hire", 0, "hire_date", "date_hired", "date_of_assumption"),
    EMPLOYMENT_STATUS("Employment status", 0, "status"),
    BANK_NAME("Bank name", 150, "bank"),
    BANK_ACCOUNT_NAME("Bank account name", 150, "account_name"),
    BANK_ACCOUNT_NUMBER("Bank account number", 50, "account_number", "account_no");

    private static final Map<String, ImportColumn> BY_HEADER = new HashMap<>();

    static {
        for (ImportColumn c : values()) {
            BY_HEADER.put(normalize(c.name()), c);
            BY_HEADER.put(normalize(c.label), c);
            for (String alias : c.aliases) BY_HEADER.put(normalize(alias), c);
        }
    }

    private final String label;
    /** Longest text allowed, or 0 when the value is parsed (dates, numbers, choices). */
    private final int maxLength;
    private final List<String> aliases;

    ImportColumn(String label, int maxLength, String... aliases) {
        this.label = label;
        this.maxLength = maxLength;
        this.aliases = List.of(aliases);
    }

    public String label() { return label; }

    public int maxLength() { return maxLength; }

    /** The column a header names, or null when it names none of them. */
    public static ImportColumn fromHeader(String header) {
        return header == null ? null : BY_HEADER.get(normalize(header));
    }

    static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }
}
