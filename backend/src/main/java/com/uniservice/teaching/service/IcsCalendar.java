package com.uniservice.teaching.service;

import com.uniservice.teaching.dto.TeachingDtos.SlotResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * Writes a timetable as an iCalendar (.ics) file: one weekly repeating event per slot from the first class on or after
 * the semester's start until its last day. Times are local ("floating"), as the timetable is, so calendars show them
 * at the same clock time wherever they are opened.
 */
public final class IcsCalendar {

    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private IcsCalendar() {}

    public static String write(String calendarName, LocalDate semesterStart, LocalDate semesterEnd, List<SlotResponse> slots, Instant now) {
        StringBuilder out = new StringBuilder();
        line(out, "BEGIN:VCALENDAR");
        line(out, "VERSION:2.0");
        line(out, "PRODID:-//UniService//Teaching timetable//EN");
        line(out, "CALSCALE:GREGORIAN");
        line(out, "METHOD:PUBLISH");
        line(out, "X-WR-CALNAME:" + escape(calendarName));
        for (SlotResponse s : slots) {
            LocalDate first = semesterStart.with(TemporalAdjusters.nextOrSame(s.dayOfWeek()));
            if (first.isAfter(semesterEnd)) continue;
            LocalDateTime start = first.atTime(s.startTime());
            LocalDateTime end = first.atTime(s.endTime());
            line(out, "BEGIN:VEVENT");
            line(out, "UID:teaching-slot-" + s.id() + "@uniservice");
            line(out, "DTSTAMP:" + UTC.format(now));
            line(out, "DTSTART:" + LOCAL.format(start));
            line(out, "DTEND:" + LOCAL.format(end));
            line(out, "RRULE:FREQ=WEEKLY;UNTIL=" + LOCAL.format(semesterEnd.atTime(23, 59, 59)));
            line(out, "SUMMARY:" + escape(s.courseCode() + " " + kind(s) + " - " + s.courseTitle()));
            line(out, "LOCATION:" + escape(s.venue()));
            if (s.lecturers() != null && !s.lecturers().isEmpty()) {
                line(out, "DESCRIPTION:" + escape("Lecturers: " + String.join(", ", s.lecturers())));
            }
            line(out, "END:VEVENT");
        }
        line(out, "END:VCALENDAR");
        return out.toString();
    }

    private static String kind(SlotResponse s) {
        String k = s.kind().name().toLowerCase();
        return Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }

    /** Escapes text values as RFC 5545 asks: backslash, semicolon, comma and line breaks. */
    static String escape(String text) {
        if (text == null) return "";
        return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n");
    }

    /** Adds one content line, folded so no physical line is longer than 75 octets, ended with CRLF. */
    private static void line(StringBuilder out, String content) {
        int octets = 0;
        int i = 0;
        while (i < content.length()) {
            int cp = content.codePointAt(i);
            int len = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (octets + len > 75) {
                out.append("\r\n ");
                octets = 1;
            }
            out.appendCodePoint(cp);
            octets += len;
            i += Character.charCount(cp);
        }
        out.append("\r\n");
    }
}
