package com.uniservice.letters.service;

import com.uniservice.auth.entity.User;
import com.uniservice.letters.dto.LetterDtos.Placeholder;
import com.uniservice.staff.entity.StaffProfile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fills {{placeholders}} in a letter template from a staff record. */
public final class LetterRenderer {

    private LetterRenderer() {}

    static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z]+)\\s*}}");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK);

    /** Everything a template may use, with a description for the template editor. */
    public static final List<Placeholder> PLACEHOLDERS = List.of(
            new Placeholder("staffName", "Full name"),
            new Placeholder("staffNumber", "Staff number"),
            new Placeholder("designation", "Present post, e.g. Senior Lecturer"),
            new Placeholder("department", "Department or unit"),
            new Placeholder("category", "Academic or non-academic"),
            new Placeholder("employmentType", "Full-time, part-time, contract or adjunct"),
            new Placeholder("gradeLevel", "Grade level"),
            new Placeholder("gradeStep", "Step on the grade"),
            new Placeholder("salaryScale", "Present scale and salary"),
            new Placeholder("dateOfFirstAppointment", "Date of first appointment"),
            new Placeholder("dateOfHire", "Date of hire"),
            new Placeholder("presentPostDate", "Date appointed to the present post"),
            new Placeholder("confirmedOn", "Date the appointment was confirmed"),
            new Placeholder("lastPromotionDate", "Date of the last promotion"),
            new Placeholder("university", "The university's full name"),
            new Placeholder("today", "Today's date"),
            new Placeholder("purpose", "Purpose the staff member gave for the letter"));

    private static final Set<String> KEYS = new HashSet<>(PLACEHOLDERS.stream().map(Placeholder::key).toList());

    public record Rendered(String text, List<String> missing) {}

    /** Placeholders a template uses that the app does not know. */
    public static List<String> unknownPlaceholders(String... texts) {
        Set<String> unknown = new LinkedHashSet<>();
        for (String t : texts) {
            if (t == null) continue;
            Matcher m = PLACEHOLDER.matcher(t);
            while (m.find()) if (!KEYS.contains(m.group(1))) unknown.add(m.group(1));
        }
        return List.copyOf(unknown);
    }

    public static Map<String, String> values(StaffProfile p, String university, LocalDate today, String purpose) {
        Map<String, String> v = new HashMap<>();
        v.put("staffName", fullName(p));
        v.put("staffNumber", p.getStaffNumber());
        v.put("designation", p.getDesignation());
        v.put("department", p.getOrgUnit() == null ? null : p.getOrgUnit().getName());
        v.put("category", p.getCategory() == null ? null : words(p.getCategory().name()).replace("non academic", "non-academic"));
        v.put("employmentType", p.getEmploymentType() == null ? null : words(p.getEmploymentType().name())
                .replace("full time", "full-time").replace("part time", "part-time"));
        v.put("gradeLevel", p.getGradeLevel() == null ? null : String.valueOf(p.getGradeLevel()));
        v.put("gradeStep", p.getGradeStep() == null ? null : String.valueOf(p.getGradeStep()));
        v.put("salaryScale", p.getPresentScaleAndSalary());
        LocalDate first = p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire();
        v.put("dateOfFirstAppointment", date(first));
        v.put("dateOfHire", date(p.getDateOfHire()));
        v.put("presentPostDate", date(p.getDateAppointedToPresentPost()));
        v.put("confirmedOn", date(p.getConfirmedOn()));
        v.put("lastPromotionDate", date(p.getLastPromotionDate()));
        v.put("university", university);
        v.put("today", date(today));
        v.put("purpose", purpose == null || purpose.isBlank() ? null : purpose.trim());
        return v;
    }

    /** Fills the text. A placeholder without a value stays as {{key}} and is listed in {@code missing}. */
    public static Rendered render(String template, Map<String, String> values) {
        if (template == null) return new Rendered(null, List.of());
        Set<String> missing = new LinkedHashSet<>();
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String key = m.group(1);
            String value = values.get(key);
            if (value == null || value.isBlank()) {
                missing.add(key);
                m.appendReplacement(out, Matcher.quoteReplacement("{{" + key + "}}"));
            } else {
                m.appendReplacement(out, Matcher.quoteReplacement(value));
            }
        }
        m.appendTail(out);
        return new Rendered(out.toString(), List.copyOf(missing));
    }

    public static boolean hasPlaceholders(String text) {
        return text != null && PLACEHOLDER.matcher(text).find();
    }

    public static String fullName(StaffProfile p) {
        User u = p.getUser();
        if (u == null) return p.getStaffNumber();
        String name = (Objects.toString(u.getFirstName(), "") + " " + Objects.toString(u.getLastName(), "")).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    static String date(LocalDate d) { return d == null ? null : DATE.format(d); }

    private static String words(String enumName) { return enumName.toLowerCase(Locale.ROOT).replace('_', ' '); }

    static List<String> merge(List<String> a, List<String> b) {
        LinkedHashSet<String> s = new LinkedHashSet<>(a);
        s.addAll(b);
        return List.copyOf(s);
    }

}
