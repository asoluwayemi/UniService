package com.uniservice.teaching.service;

import com.uniservice.teaching.dto.TeachingDtos.Clash;
import com.uniservice.teaching.dto.TeachingDtos.SlotResponse;

import java.util.*;
import java.util.function.Predicate;

/** Finds slots that meet at the same time in the same venue, or with a lecturer who would have to be in two places. */
public final class TimetableClashes {

    private TimetableClashes() {}

    /** A slot as placed in a semester, with the lecturers (staff profile id to name) of its course. */
    public record PlacedSlot(SlotResponse slot, Map<Long, String> lecturers) {}

    /** Every clash between two slots of {@code all} in which at least one slot passes {@code ofInterest}. */
    public static List<Clash> find(List<PlacedSlot> all, Predicate<PlacedSlot> ofInterest) {
        List<PlacedSlot> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparing((PlacedSlot p) -> p.slot().dayOfWeek())
                .thenComparing(p -> p.slot().startTime())
                .thenComparing(p -> p.slot().id() == null ? Long.MAX_VALUE : p.slot().id()));
        List<Clash> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            PlacedSlot a = sorted.get(i);
            for (int j = i + 1; j < sorted.size(); j++) {
                PlacedSlot b = sorted.get(j);
                if (a.slot().dayOfWeek() != b.slot().dayOfWeek()) break;
                if (!b.slot().startTime().isBefore(a.slot().endTime())) continue;
                if (!overlaps(a.slot(), b.slot())) continue;
                if (!ofInterest.test(a) && !ofInterest.test(b)) continue;
                if (sameVenue(a.slot().venue(), b.slot().venue())) {
                    out.add(new Clash("VENUE", a.slot().venue(), a.slot(), b.slot(),
                            a.slot().venue() + " is booked for " + a.slot().courseCode() + " and " + b.slot().courseCode()
                                    + " at the same time on " + day(a.slot())));
                }
                for (Map.Entry<Long, String> l : a.lecturers().entrySet()) {
                    if (!b.lecturers().containsKey(l.getKey())) continue;
                    String what = a.slot().courseCode().equals(b.slot().courseCode()) ? "two " + a.slot().courseCode() + " classes"
                            : a.slot().courseCode() + " and " + b.slot().courseCode();
                    out.add(new Clash("LECTURER", l.getValue(), a.slot(), b.slot(),
                            l.getValue() + " teaches " + what + " at the same time on " + day(a.slot())));
                }
            }
        }
        return out;
    }

    static boolean overlaps(SlotResponse a, SlotResponse b) {
        return a.dayOfWeek() == b.dayOfWeek() && a.startTime().isBefore(b.endTime()) && b.startTime().isBefore(a.endTime());
    }

    static boolean sameVenue(String a, String b) {
        return normalise(a).equals(normalise(b));
    }

    private static String normalise(String venue) {
        return venue == null ? "" : venue.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String day(SlotResponse s) {
        String d = s.dayOfWeek().name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(d.charAt(0)) + d.substring(1);
    }
}
