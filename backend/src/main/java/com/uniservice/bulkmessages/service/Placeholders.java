package com.uniservice.bulkmessages.service;

import com.uniservice.auth.entity.User;
import com.uniservice.staff.entity.StaffProfile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fills {@code {firstName}}-style placeholders in a message with each recipient's own details. */
public final class Placeholders {
    private Placeholders() {}

    public static final List<String> NAMES = List.of("firstName", "lastName", "fullName", "staffNumber", "unit", "designation");

    private static final Pattern TOKEN = Pattern.compile("\\{([A-Za-z]+)}");

    /** Throws when the text uses a placeholder that does not exist, naming it. */
    public static void check(String text, String where) {
        if (text == null) return;
        TreeSet<String> unknown = new TreeSet<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            if (!NAMES.contains(m.group(1))) unknown.add("{" + m.group(1) + "}");
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("The " + where + " uses " + String.join(", ", unknown)
                    + ", which is not a placeholder. Use one of: "
                    + String.join(", ", NAMES.stream().map(n -> "{" + n + "}").toList()));
        }
    }

    public static String fill(String text, StaffProfile s) {
        if (text == null) return null;
        Map<String, String> values = values(s);
        Matcher m = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = values.get(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(v == null ? m.group() : v));
        }
        m.appendTail(out);
        return out.toString();
    }

    static Map<String, String> values(StaffProfile s) {
        User u = s.getUser();
        String first = u == null || u.getFirstName() == null ? "" : u.getFirstName().trim();
        String last = u == null || u.getLastName() == null ? "" : u.getLastName().trim();
        Map<String, String> v = new LinkedHashMap<>();
        v.put("firstName", first.isEmpty() ? "colleague" : first);
        v.put("lastName", last);
        v.put("fullName", staffName(s));
        v.put("staffNumber", s.getStaffNumber() == null ? "" : s.getStaffNumber());
        v.put("unit", s.getOrgUnit() == null ? "" : s.getOrgUnit().getName());
        v.put("designation", s.getDesignation() == null ? "" : s.getDesignation());
        return v;
    }

    public static String staffName(StaffProfile s) {
        User u = s.getUser();
        if (u == null) return s.getStaffNumber();
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }
}
