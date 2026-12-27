package com.uniservice.research.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Matches author names as they appear in references ("Obi, Ada", "Ada C. Obi", "A. Obi") to staff names. */
public final class AuthorNames {

    private AuthorNames() {}

    record Parts(String last, String firstInitial) {}

    static Parts parts(String name) {
        if (name == null || name.isBlank()) return new Parts("", "");
        String last;
        String rest;
        int comma = name.indexOf(',');
        if (comma >= 0) {
            last = name.substring(0, comma);
            rest = name.substring(comma + 1);
        } else {
            List<String> tokens = Arrays.stream(name.strip().split("\\s+")).toList();
            last = tokens.get(tokens.size() - 1);
            rest = String.join(" ", tokens.subList(0, tokens.size() - 1));
        }
        String r = normalise(rest.replace('.', ' ').replace('-', ' '));
        return new Parts(normalise(last).replace(" ", ""), r.isEmpty() ? "" : r.substring(0, 1));
    }

    /** True when the last names agree and, if the reference gives a first name or initial, so does its first letter. */
    public static boolean matches(String authorName, String firstName, String lastName) {
        Parts a = parts(authorName);
        if (a.last().isEmpty()) return false;
        String staffLast = normalise(lastName).replace(" ", "");
        if (!a.last().equals(staffLast)) return false;
        if (a.firstInitial().isEmpty()) return true;
        String staffFirst = normalise(firstName);
        return !staffFirst.isEmpty() && staffFirst.startsWith(a.firstInitial());
    }

    static String normalise(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", "").replaceAll("\\s+", " ").strip();
    }
}
