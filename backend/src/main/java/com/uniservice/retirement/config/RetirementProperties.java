package com.uniservice.retirement.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The statutory retirement rule and the retirement planning settings, all under {@code app.retirement.*}. The rule
 * itself lives in {@link com.uniservice.retirement.service.RetirementRule}; every other module asks it.
 *
 * <p>Defaults follow the Nigerian rules: the Public Service Rules (compulsory retirement at 65 years of age or after
 * 35 years of pensionable service, whichever is earlier) and the Universities (Miscellaneous Provisions) (Amendment)
 * Act 2012, which raised the retirement age of academic staff on the professorial cadre to 70.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.retirement")
public class RetirementProperties {

    /** Compulsory retirement age for everyone not on the professorial cadre. */
    private int retirementAge = 65;

    /** Retirement age for academic staff on the professorial cadre. */
    private int professorialRetirementAge = 70;

    /** Years of pensionable service after which staff retire, counted from the date of first appointment. */
    private int maxServiceYears = 35;

    /**
     * Whether the years-of-service limit also applies to the professorial cadre. The 2012 Act sets their retirement by
     * age alone, so this is off by default.
     */
    private boolean professorialServiceLimit = false;

    /**
     * Designations (or cadre names) on the professorial cadre, matched case-insensitively anywhere in the staff
     * member's designation or cadre: Professor and Reader (Associate Professor) in Nigerian universities.
     */
    private List<String> professorialTitles = new ArrayList<>(List.of("Professor", "Reader", "Professorial"));

    /** Titles that contain a professorial word but are not on the cadre. Checked before the titles above. */
    private List<String> nonProfessorialTitles = new ArrayList<>(List.of("Assistant Professor"));

    /**
     * Someone born on 29 February reaches the age on 28 February in a year that is not a leap year (the default), or on
     * 1 March when this is true.
     */
    private boolean leapDayBirthdayOnMarchFirst = false;

    /** Months before retirement at which the staff member and their head are told; each is sent once. */
    private List<Integer> noticeMonths = new ArrayList<>(List.of(12, 6, 3));

    /** Send the milestone notices from a daily job. */
    private boolean noticesEnabled = true;

    /** How close to the retirement date (in months) HR may open the retirement exit case. */
    private int caseWindowMonths = 12;

    /** The yearly investment return assumed for the pension projection until the staff member changes it, in percent. */
    private BigDecimal defaultAnnualReturn = new BigDecimal("10");
}
