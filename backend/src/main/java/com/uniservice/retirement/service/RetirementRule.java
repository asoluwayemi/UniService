package com.uniservice.retirement.service;

import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Month;
import java.util.Locale;

/**
 * The one place that works out a staff member's statutory retirement date (settings: {@link RetirementProperties}).
 *
 * <ul>
 *   <li>Academic staff on the professorial cadre retire at 70 (age only, unless the service limit is switched on).</li>
 *   <li>Everyone else retires at 65 or after 35 years of pensionable service, whichever comes first.</li>
 *   <li>Contract and adjunct staff are not on a pensionable appointment and have no statutory retirement date.</li>
 * </ul>
 * Pensionable service counts from the date of first appointment, or the hire date when that is not recorded.
 */
@Component
@RequiredArgsConstructor
public class RetirementRule {

    public enum Basis { AGE, SERVICE }

    /**
     * A retirement date and why: the date reached first, the two candidate dates, and the rule in words.
     *
     * @param date      the retirement date
     * @param basis     whether age or years of service set it
     * @param label     short label, e.g. "Age 65" or "35 years of service" or "Age 70 (professorial cadre)"
     * @param rule      the rule that applies to this person, in words
     */
    public record Result(LocalDate date, Basis basis, String label, String rule, boolean professorial,
                         int retirementAge, LocalDate byAge, LocalDate byService, LocalDate serviceStart) {}

    private final RetirementProperties props;

    /** Null when the staff member has no statutory retirement date or the dates needed are missing. */
    public Result retirement(StaffProfile p) {
        if (!isPensionable(p)) return null;
        boolean professorial = isProfessorial(p);
        int age = professorial ? props.getProfessorialRetirementAge() : props.getRetirementAge();
        boolean serviceLimit = !professorial || props.isProfessorialServiceLimit();
        LocalDate byAge = p.getDateOfBirth() == null ? null : reachAge(p.getDateOfBirth(), age);
        LocalDate start = serviceStart(p);
        LocalDate byService = start == null || !serviceLimit ? null : start.plusYears(props.getMaxServiceYears());
        String rule = ruleText(professorial, age, serviceLimit);
        if (byAge == null && byService == null) return null;
        // A professor whose date of birth is missing has no date: the service limit does not apply to them.
        if (byService == null || (byAge != null && !byAge.isAfter(byService))) {
            return new Result(byAge, Basis.AGE, "Age " + age + (professorial ? " (professorial cadre)" : ""), rule,
                    professorial, age, byAge, byService, start);
        }
        return new Result(byService, Basis.SERVICE, props.getMaxServiceYears() + " years of service", rule,
                professorial, age, byAge, byService, start);
    }

    /** Permanent and pensionable: not on a contract or adjunct appointment. */
    public static boolean isPensionable(StaffProfile p) {
        return p.getEmploymentType() != EmploymentType.CONTRACT && p.getEmploymentType() != EmploymentType.ADJUNCT;
    }

    /** Academic staff whose designation or cadre is on the professorial cadre. */
    public boolean isProfessorial(StaffProfile p) {
        if (p.getCategory() != null && p.getCategory() != StaffCategory.ACADEMIC) return false;
        return isProfessorialTitle(p.getDesignation()) || isProfessorialTitle(p.getCadre());
    }

    boolean isProfessorialTitle(String title) {
        if (title == null || title.isBlank()) return false;
        String t = title.toLowerCase(Locale.ROOT);
        for (String not : props.getNonProfessorialTitles()) {
            if (!not.isBlank() && t.contains(not.toLowerCase(Locale.ROOT))) return false;
        }
        for (String yes : props.getProfessorialTitles()) {
            if (!yes.isBlank() && t.contains(yes.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    public static LocalDate serviceStart(StaffProfile p) {
        return p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire();
    }

    /** The day someone born on {@code birth} reaches {@code age}, with the 29 February setting applied. */
    LocalDate reachAge(LocalDate birth, int age) {
        LocalDate date = birth.plusYears(age); // 29 Feb becomes 28 Feb in a common year
        boolean leapBirthday = birth.getMonth() == Month.FEBRUARY && birth.getDayOfMonth() == 29;
        if (leapBirthday && date.getDayOfMonth() == 28 && props.isLeapDayBirthdayOnMarchFirst()) {
            return date.plusDays(1);
        }
        return date;
    }

    private String ruleText(boolean professorial, int age, boolean serviceLimit) {
        String who = professorial ? "Professorial cadre: " : "";
        return serviceLimit
                ? who + "age " + age + " or " + props.getMaxServiceYears() + " years of pensionable service, whichever is earlier"
                : who + "age " + age;
    }
}
