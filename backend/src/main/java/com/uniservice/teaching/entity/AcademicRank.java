package com.uniservice.teaching.entity;

import java.util.Locale;

/** Academic ranks that carry a teaching-load norm, read from a staff member's designation. */
public enum AcademicRank {
    GRADUATE_ASSISTANT("Graduate Assistant", 6),
    ASSISTANT_LECTURER("Assistant Lecturer", 9),
    LECTURER_II("Lecturer II", 12),
    LECTURER_I("Lecturer I", 12),
    SENIOR_LECTURER("Senior Lecturer", 12),
    READER("Reader / Associate Professor", 9),
    PROFESSOR("Professor", 9),
    OTHER("Other / not recorded", 12);

    private final String label;
    private final int defaultHours;

    AcademicRank(String label, int defaultHours) {
        this.label = label;
        this.defaultHours = defaultHours;
    }

    public String label() { return label; }
    public int defaultHours() { return defaultHours; }

    /** The rank a designation such as "Senior Lecturer" or "Lecturer 1" names; OTHER when none matches. */
    public static AcademicRank fromDesignation(String designation) {
        if (designation == null) return OTHER;
        String d = designation.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (d.contains("graduate assistant")) return GRADUATE_ASSISTANT;
        if (d.contains("assistant lecturer")) return ASSISTANT_LECTURER;
        if (d.contains("senior lecturer")) return SENIOR_LECTURER;
        if (d.contains("reader") || d.contains("associate professor")) return READER;
        if (d.contains("professor")) return PROFESSOR;
        if (d.matches(".*\\blecturer (ii|2)\\b.*")) return LECTURER_II;
        if (d.matches(".*\\blecturer (i|1)\\b.*")) return LECTURER_I;
        if (d.contains("lecturer")) return LECTURER_II;
        return OTHER;
    }
}
