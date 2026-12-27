package com.uniservice.reports.pack;

import java.util.Locale;

/**
 * File formats offered. Spreadsheets are CSV (UTF-8 with a byte-order mark so Excel opens it with the right
 * characters): no Excel library is available to the build.
 */
public enum ReportFormat {
    CSV("csv", "text/csv; charset=UTF-8"),
    PDF("pdf", "application/pdf");

    private final String extension;
    private final String contentType;

    ReportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    public String extension() { return extension; }
    public String contentType() { return contentType; }

    public static ReportFormat parse(String value) {
        String v = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "csv", "excel", "xlsx" -> CSV;
            case "pdf" -> PDF;
            default -> throw new IllegalArgumentException("Choose csv or pdf as the format.");
        };
    }
}
