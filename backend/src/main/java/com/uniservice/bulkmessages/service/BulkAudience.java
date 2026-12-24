package com.uniservice.bulkmessages.service;

import com.uniservice.announcements.service.AnnouncementService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Works out who a bulk message reaches, and each person's usable email address and phone number. */
@Component
@RequiredArgsConstructor
public class BulkAudience {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final StaffProfileRepository staffProfiles;

    /**
     * Serving staff (anyone not separated) the message is for: exactly the hand-picked ones when any are chosen,
     * otherwise those matching every filter. Units include their sub-units, as for announcements.
     */
    public List<StaffProfile> resolve(StaffCategory category, Collection<OrgUnit> units, Integer gradeMin, Integer gradeMax,
                                      Collection<Long> chosenIds) {
        List<StaffProfile> serving = staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED);
        List<StaffProfile> out;
        if (chosenIds != null && !chosenIds.isEmpty()) {
            Set<Long> ids = new HashSet<>(chosenIds);
            out = serving.stream().filter(s -> ids.contains(s.getId())).toList();
        } else {
            out = serving.stream().filter(s -> matches(s, category, units, gradeMin, gradeMax)).toList();
        }
        return out.stream()
                .sorted(Comparator.comparing(Placeholders::staffName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    static boolean matches(StaffProfile s, StaffCategory category, Collection<OrgUnit> units, Integer gradeMin, Integer gradeMax) {
        if (!AnnouncementService.reaches(category, units == null ? List.of() : units, Optional.of(s))) return false;
        if (gradeMin == null && gradeMax == null) return true;
        Integer g = s.getGradeLevel();
        if (g == null) return false;
        return (gradeMin == null || g >= gradeMin) && (gradeMax == null || g <= gradeMax);
    }

    public static String label(StaffCategory category, Collection<OrgUnit> units, Integer gradeMin, Integer gradeMax, int chosen) {
        if (chosen > 0) return chosen == 1 ? "1 chosen staff member" : chosen + " chosen staff members";
        StringBuilder sb = new StringBuilder(category == null ? "All serving staff"
                : category == StaffCategory.ACADEMIC ? "Academic staff" : "Non-academic staff");
        if (units != null && !units.isEmpty()) {
            sb.append(" in ").append(units.stream().map(OrgUnit::getName).sorted(String.CASE_INSENSITIVE_ORDER)
                    .collect(Collectors.joining(", ")));
        }
        if (gradeMin != null && gradeMax != null) sb.append(gradeMin.equals(gradeMax)
                ? ", grade level " + gradeMin : ", grade levels " + gradeMin + " to " + gradeMax);
        else if (gradeMin != null) sb.append(", grade level ").append(gradeMin).append(" and above");
        else if (gradeMax != null) sb.append(", grade level ").append(gradeMax).append(" and below");
        String label = sb.toString();
        return label.length() > 500 ? label.substring(0, 497) + "..." : label;
    }

    /** The person's email address, or null when there is none that looks usable. */
    public static String email(StaffProfile s) {
        String e = s.getUser() == null || s.getUser().getEmail() == null ? "" : s.getUser().getEmail().trim();
        return EMAIL.matcher(e).matches() ? e : null;
    }

    /** The phone number from the staff profile without spaces or punctuation, or null when it has under 7 digits. */
    public static String phone(StaffProfile s) {
        String p = s.getPhone() == null ? "" : s.getPhone().trim();
        String digits = p.replaceAll("\\D", "");
        if (digits.length() < 7 || digits.length() > 15) return null;
        return (p.startsWith("+") ? "+" : "") + digits;
    }

    /** Whether the person has turned notifications off; bulk messages respect it. */
    public static boolean optedOut(StaffProfile s) {
        return s.getUser() != null && !s.getUser().isNotificationsEnabled();
    }
}
