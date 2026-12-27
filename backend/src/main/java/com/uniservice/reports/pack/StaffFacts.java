package com.uniservice.reports.pack;

import com.uniservice.staff.entity.AcademicQualification;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The rules the reports use to sort staff into categories, qualification bands and employment modes. */
public final class StaffFacts {

    private StaffFacts() {}

    /** Non-teaching staff on this grade level or below count as junior staff. */
    public static final int JUNIOR_MAX_GRADE = 6;

    public static final String ACADEMIC = "Academic";
    public static final String SENIOR = "Senior non-teaching";
    public static final String JUNIOR = "Junior";
    public static final List<String> CATEGORIES = List.of(ACADEMIC, SENIOR, JUNIOR);

    public enum QualBand {
        PHD("PhD"), MASTERS("Masters"), OTHER("Other"), NONE("Not recorded");
        private final String label;
        QualBand(String label) { this.label = label; }
        public String label() { return label; }
    }

    public static final String FULL_TIME = "Full-time";
    public static final String CONTRACT = "Contract";
    public static final String PART_TIME = "Part-time / visiting";
    public static final List<String> MODES = List.of(FULL_TIME, CONTRACT, PART_TIME);

    private static final Set<String> DOCTORATES = Set.of("phd", "dphil", "doctor", "doctorate", "dsc", "edd", "dba", "dlitt", "lld", "dr");
    private static final Set<String> MASTERS = Set.of("msc", "ma", "mba", "med", "mphil", "meng", "mtech", "llm", "mpa", "mph",
            "march", "mres", "mfa", "mcom", "mstat", "mlis", "msw", "mag", "master", "masters", "mpharm", "mnurs");

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    public static String category(StaffProfile p) {
        if (p.getCategory() == StaffCategory.ACADEMIC) return ACADEMIC;
        Integer gl = p.getGradeLevel();
        return gl != null && gl <= JUNIOR_MAX_GRADE ? JUNIOR : SENIOR;
    }

    public static String mode(EmploymentType type) {
        if (type == null) return FULL_TIME;
        return switch (type) {
            case FULL_TIME -> FULL_TIME;
            case CONTRACT -> CONTRACT;
            case PART_TIME, ADJUNCT -> PART_TIME;
        };
    }

    /** Reads the band from the first word of a degree: "Ph.D.", "M.Sc. Physics", "Master of Arts". */
    public static QualBand band(String degree) {
        if (degree == null || degree.isBlank()) return QualBand.NONE;
        String first = degree.trim().split("\\s+")[0].toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (DOCTORATES.contains(first)) return QualBand.PHD;
        if (MASTERS.contains(first)) return QualBand.MASTERS;
        return QualBand.OTHER;
    }

    /** The highest qualification: doctorate over masters over anything else, then the most recent. */
    public static AcademicQualification highest(List<AcademicQualification> quals) {
        if (quals == null || quals.isEmpty()) return null;
        return quals.stream().min(Comparator
                .comparing((AcademicQualification q) -> band(q.getDegree()).ordinal())
                .thenComparing(q -> q.getYearObtained() == null ? 0 : -q.getYearObtained())).orElse(null);
    }

    public static String describe(AcademicQualification q) {
        if (q == null) return "";
        String s = q.getDegree() == null ? "" : q.getDegree().trim();
        if (q.getFieldOfStudy() != null && !q.getFieldOfStudy().isBlank()) s += " (" + q.getFieldOfStudy().trim() + ")";
        if (q.getYearObtained() != null) s += ", " + q.getYearObtained();
        return s;
    }

    public static String name(StaffProfile p) {
        if (p.getUser() == null) return "";
        String last = p.getUser().getLastName() == null ? "" : p.getUser().getLastName().trim();
        String first = p.getUser().getFirstName() == null ? "" : p.getUser().getFirstName().trim();
        if (last.isEmpty()) return first;
        return first.isEmpty() ? last : last + ", " + first;
    }

    public static String date(LocalDate d) { return d == null ? "" : d.toString(); }

    public static String longDate(LocalDate d) { return d == null ? "" : DAY.format(d); }

    public static String title(Enum<?> e) {
        if (e == null) return "";
        String s = e.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
