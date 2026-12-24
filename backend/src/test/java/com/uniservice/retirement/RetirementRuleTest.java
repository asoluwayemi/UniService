package com.uniservice.retirement;

import com.uniservice.retirement.config.RetirementProperties;
import com.uniservice.retirement.service.RetirementRule;
import com.uniservice.retirement.service.RetirementRule.Basis;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RetirementRuleTest {

    private final RetirementProperties props = new RetirementProperties();
    private final RetirementRule rule = new RetirementRule(props);

    private static StaffProfile staff(StaffCategory category, String designation, LocalDate dob, LocalDate firstAppointment) {
        return StaffProfile.builder().staffNumber("S-1").category(category).designation(designation)
                .employmentType(EmploymentType.FULL_TIME).dateOfBirth(dob).dateOfFirstAppointment(firstAppointment)
                .dateOfHire(firstAppointment).build();
    }

    @Test
    void everyoneElse_retiresAtTheEarlierOf65And35YearsOfService() {
        // Joined at 22: 35 years of service (2027-03-01) comes before age 65 (2030-05-10).
        var early = rule.retirement(staff(StaffCategory.NON_ACADEMIC, "Chief Executive Officer", LocalDate.of(1965, 5, 10), LocalDate.of(1992, 3, 1)));
        assertThat(early.date()).isEqualTo(LocalDate.of(2027, 3, 1));
        assertThat(early.basis()).isEqualTo(Basis.SERVICE);
        assertThat(early.label()).isEqualTo("35 years of service");
        assertThat(early.byAge()).isEqualTo(LocalDate.of(2030, 5, 10));
        assertThat(early.rule()).isEqualTo("age 65 or 35 years of pensionable service, whichever is earlier");

        // Joined at 40: age 65 comes first.
        var late = rule.retirement(staff(StaffCategory.ACADEMIC, "Senior Lecturer", LocalDate.of(1962, 8, 1), LocalDate.of(2002, 1, 1)));
        assertThat(late.date()).isEqualTo(LocalDate.of(2027, 8, 1));
        assertThat(late.basis()).isEqualTo(Basis.AGE);
        assertThat(late.label()).isEqualTo("Age 65");
        assertThat(late.professorial()).isFalse();
    }

    @Test
    void theDayBothLimitsMeet_countsAsAge() {
        var r = rule.retirement(staff(StaffCategory.NON_ACADEMIC, "Registrar", LocalDate.of(1970, 1, 1), LocalDate.of(2000, 1, 1)));
        assertThat(r.date()).isEqualTo(LocalDate.of(2035, 1, 1));
        assertThat(r.basis()).isEqualTo(Basis.AGE);
    }

    @Test
    void professorialCadre_retiresAt70_byAgeAlone_evenAfter35YearsOfService() {
        // First appointed at 25, so 35 years of service would end at 60; the professorial cadre ignores that.
        var prof = rule.retirement(staff(StaffCategory.ACADEMIC, "Professor of Chemistry", LocalDate.of(1960, 4, 4), LocalDate.of(1985, 4, 4)));
        assertThat(prof.date()).isEqualTo(LocalDate.of(2030, 4, 4));
        assertThat(prof.label()).isEqualTo("Age 70 (professorial cadre)");
        assertThat(prof.byService()).isNull();
        assertThat(prof.rule()).isEqualTo("Professorial cadre: age 70");

        // Readers are on the professorial cadre too, and so is anyone whose cadre says so.
        assertThat(rule.retirement(staff(StaffCategory.ACADEMIC, "Reader", LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1))).date())
                .isEqualTo(LocalDate.of(2030, 4, 4));
        StaffProfile byCadre = staff(StaffCategory.ACADEMIC, "Head of Department", LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1));
        byCadre.setCadre("Professorial");
        assertThat(rule.retirement(byCadre).professorial()).isTrue();
    }

    @Test
    void assistantProfessors_nonAcademicStaff_andContractStaff_areNotOnTheProfessorialCadre() {
        assertThat(rule.retirement(staff(StaffCategory.ACADEMIC, "Assistant Professor", LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1))).label())
                .isEqualTo("Age 65");
        assertThat(rule.retirement(staff(StaffCategory.NON_ACADEMIC, "Professor's Secretary", LocalDate.of(1960, 4, 4), LocalDate.of(2000, 1, 1))).label())
                .isEqualTo("Age 65");
        StaffProfile contract = staff(StaffCategory.ACADEMIC, "Visiting Professor", LocalDate.of(1950, 1, 1), LocalDate.of(2020, 1, 1));
        contract.setEmploymentType(EmploymentType.CONTRACT);
        assertThat(rule.retirement(contract)).isNull();
    }

    @Test
    void professorialServiceLimit_canBeSwitchedOn() {
        props.setProfessorialServiceLimit(true);
        var r = rule.retirement(staff(StaffCategory.ACADEMIC, "Professor", LocalDate.of(1960, 4, 4), LocalDate.of(1985, 4, 4)));
        assertThat(r.date()).isEqualTo(LocalDate.of(2020, 4, 4));
        assertThat(r.basis()).isEqualTo(Basis.SERVICE);
    }

    @Test
    void settingsChangeTheAges() {
        props.setRetirementAge(60);
        props.setMaxServiceYears(30);
        var r = rule.retirement(staff(StaffCategory.NON_ACADEMIC, "Driver", LocalDate.of(1970, 6, 1), LocalDate.of(1995, 6, 1)));
        assertThat(r.date()).isEqualTo(LocalDate.of(2025, 6, 1));
        assertThat(r.label()).isEqualTo("30 years of service");
    }

    @Test
    void bornOn29February_reachesTheAgeOn28FebruaryInACommonYear_or1MarchWhenSet() {
        // 1964 + 65 = 2029, not a leap year.
        StaffProfile leap = staff(StaffCategory.NON_ACADEMIC, "Accountant", LocalDate.of(1964, 2, 29), LocalDate.of(2000, 1, 1));
        assertThat(rule.retirement(leap).date()).isEqualTo(LocalDate.of(2029, 2, 28));

        props.setLeapDayBirthdayOnMarchFirst(true);
        assertThat(rule.retirement(leap).date()).isEqualTo(LocalDate.of(2029, 3, 1));

        // Reaching the age in a leap year: the birthday exists, so the setting changes nothing.
        StaffProfile leapToLeap = staff(StaffCategory.NON_ACADEMIC, "Accountant", LocalDate.of(1960, 2, 29), LocalDate.of(2000, 1, 1));
        props.setRetirementAge(68); // 1960 + 68 = 2028
        assertThat(rule.retirement(leapToLeap).date()).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void missingDates_fallBackToWhatIsKnown() {
        StaffProfile noBirth = staff(StaffCategory.NON_ACADEMIC, "Clerk", null, LocalDate.of(2000, 2, 1));
        assertThat(rule.retirement(noBirth).date()).isEqualTo(LocalDate.of(2035, 2, 1));

        StaffProfile noAppointment = staff(StaffCategory.NON_ACADEMIC, "Clerk", LocalDate.of(1980, 2, 1), null);
        assertThat(rule.retirement(noAppointment).date()).isEqualTo(LocalDate.of(2045, 2, 1));

        StaffProfile hireOnly = staff(StaffCategory.NON_ACADEMIC, "Clerk", LocalDate.of(1980, 2, 1), null);
        hireOnly.setDateOfHire(LocalDate.of(2001, 1, 1));
        assertThat(rule.retirement(hireOnly).date()).as("hire date stands in for first appointment").isEqualTo(LocalDate.of(2036, 1, 1));

        StaffProfile professorNoBirth = staff(StaffCategory.ACADEMIC, "Professor", null, LocalDate.of(1990, 1, 1));
        assertThat(rule.retirement(professorNoBirth)).isNull();

        assertThat(rule.retirement(staff(StaffCategory.NON_ACADEMIC, "Clerk", null, null))).isNull();
    }
}
