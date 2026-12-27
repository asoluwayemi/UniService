package com.uniservice.reports.pack;

import java.util.Arrays;
import java.util.Locale;

/** The reports in the pack, by the slug used in the download URL. */
public enum ReportKind {
    NOMINAL_ROLL("nominal-roll", "Nominal roll"),
    STAFF_STRENGTH("staff-strength", "Staff strength"),
    NUC_ACADEMIC_RETURN("nuc-academic-return", "Academic staff return (NUC format)"),
    MOVEMENTS("movements", "Staff movements during the year"),
    LEAVE_TRAINING("leave-training", "Leave and training summary");

    private final String slug;
    private final String title;

    ReportKind(String slug, String title) {
        this.slug = slug;
        this.title = title;
    }

    public String slug() { return slug; }
    public String title() { return title; }

    public static ReportKind fromSlug(String slug) {
        String s = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(k -> k.slug.equals(s)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("There is no report called " + slug + "."));
    }
}
