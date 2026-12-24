package com.uniservice.staffimport;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.*;
import com.uniservice.staffimport.service.ImportColumn;
import com.uniservice.staffimport.service.StaffImportCsv;
import com.uniservice.staffimport.service.StaffImportPlanner;
import com.uniservice.staffimport.service.StaffImportPlanner.Action;
import com.uniservice.staffimport.service.StaffImportPlanner.CellError;
import com.uniservice.staffimport.service.StaffImportPlanner.Lookups;
import com.uniservice.staffimport.service.StaffImportPlanner.PlannedRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class StaffImportPlannerTest {

    static final String HEADER = "Staff number,First name,Last name,Email,Phone,Gender,Date of birth,Staff category,"
            + "Employment type,Unit,Designation,Grade level,Grade step,Date of first appointment,Date of hire,"
            + "Employment status,Bank name,Bank account name,Bank account number\n";

    private User adaUser;
    private User looseUser;
    private StaffProfile ada;
    private OrgUnit ict;
    private OrgUnit registry;

    @BeforeEach
    void setUp() {
        adaUser = user(1L, "ada", "ada@uni.edu", "Ada", "Obi");
        looseUser = user(2L, "kemi", "kemi@uni.edu", "Kemi", "Ade");
        ict = OrgUnit.builder().name("ICT Centre").code("ICT").build();
        ict.setId(10L);
        registry = OrgUnit.builder().name("Registry").code("REG").build();
        registry.setId(11L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UNI/001").category(StaffCategory.ACADEMIC)
                .employmentType(EmploymentType.FULL_TIME).dateOfHire(LocalDate.of(2015, 1, 5))
                .orgUnit(ict).designation("Lecturer II").gradeLevel(8).gradeStep(2)
                .dateOfBirth(LocalDate.of(1985, 3, 14)).build();
        ada.setId(100L);
    }

    static User user(Long id, String username, String email, String first, String last) {
        User u = User.builder().username(username).email(email).firstName(first).lastName(last).passwordHash("x").build();
        u.setId(id);
        return u;
    }

    private List<PlannedRow> plan(String rows) {
        return plan(rows, Set.of());
    }

    private List<PlannedRow> plan(String rows, Set<String> scales) {
        StaffImportPlanner planner = new StaffImportPlanner(new Lookups(List.of(ada), List.of(adaUser, looseUser),
                List.of(ict, registry), scales, LocalDate.of(2026, 12, 24)));
        return planner.plan(StaffImportCsv.parse((HEADER + rows).getBytes(StandardCharsets.UTF_8)).rows());
    }

    @Test
    void aCompleteNewRowIsNew() {
        PlannedRow row = plan("UNI/002,Bola,Bello,bola@uni.edu,+234 803 000 0000,F,14/03/1990,Non-academic,,reg,"
                + "Clerical Officer,5,1,2019-02-01,2019-02-01,,First Bank,Bola Bello,0123456789\n").get(0);

        assertThat(row.errors()).isEmpty();
        assertThat(row.action()).isEqualTo(Action.NEW);
        assertThat(row.name()).isEqualTo("Bola Bello");
        assertThat(row.<Gender>value(ImportColumn.GENDER)).isEqualTo(Gender.FEMALE);
        assertThat(row.<StaffCategory>value(ImportColumn.STAFF_CATEGORY)).isEqualTo(StaffCategory.NON_ACADEMIC);
        assertThat(row.<LocalDate>value(ImportColumn.DATE_OF_BIRTH)).isEqualTo(LocalDate.of(1990, 3, 14));
        assertThat(row.<OrgUnit>value(ImportColumn.UNIT)).isSameAs(registry);
        assertThat(row.<Integer>value(ImportColumn.GRADE_LEVEL)).isEqualTo(5);
    }

    @Test
    void aNewRowNeedsTheBasicDetails() {
        PlannedRow row = plan("UNI/002,Bola,,,,,,,,,,,,,,,,,\n").get(0);
        assertThat(row.action()).isEqualTo(Action.ERROR);
        assertThat(row.errors()).extracting(CellError::column)
                .containsExactly("Last name", "Email", "Staff category", "Date of hire");
        assertThat(row.errors()).allMatch(e -> e.message().equals("Needed for a new staff member"));
    }

    @Test
    void listsEveryProblemAgainstItsCell() {
        PlannedRow row = plan("UNI/009,Chi,Eze,not-an-email,abc,X,31/02/1990,Teaching staff,,Nowhere,,8,99,"
                + "tomorrow,2019-13-01,Gone,,,12AB\n").get(0);

        assertThat(row.action()).isEqualTo(Action.ERROR);
        assertThat(row.errors()).extracting(e -> e.column() + ": " + e.message()).containsExactlyInAnyOrder(
                "Bank account number: Use digits only",
                "Phone: Not a phone number: use digits, spaces and an optional leading +",
                "Email: Not an email address",
                "Gender: \"X\" is not allowed. Use one of: Male, Female, Other",
                "Staff category: \"Teaching staff\" is not allowed. Use one of: Academic, Non-academic",
                "Employment status: \"Gone\" is not allowed. Use one of: Active, On leave, Suspended, Separated",
                "Date of birth: \"31/02/1990\" is not a date. Use YYYY-MM-DD, for example 1985-03-14",
                "Date of first appointment: \"tomorrow\" is not a date. Use YYYY-MM-DD, for example 1985-03-14",
                "Date of hire: \"2019-13-01\" is not a date. Use YYYY-MM-DD, for example 1985-03-14",
                "Unit: Unknown unit \"Nowhere\". Use a unit code or name from Organisation",
                "Grade step: Must be between 1 and 15");
    }

    @Test
    void duplicatesInTheFileAndInTheRecordsAreCaught() {
        List<PlannedRow> rows = plan("UNI/002,Bola,Bello,bola@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n"
                + "uni/002,Bisi,Bello,bisi@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n"
                + "UNI/003,Dayo,Ojo,BOLA@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n"
                + "UNI/004,Efe,Ugo,ada@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n"
                + "ada,Fola,Ige,fola@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n");

        assertThat(rows.get(0).action()).isEqualTo(Action.NEW);
        assertThat(rows.get(1).errors()).containsExactly(new CellError("Staff number", "Same staff number as row 2"));
        assertThat(rows.get(2).errors()).containsExactly(new CellError("Email", "Same email as row 2"));
        assertThat(rows.get(3).errors()).containsExactly(new CellError("Email", "Already used by staff number UNI/001"));
        assertThat(rows.get(4).errors()).containsExactly(new CellError("Staff number",
                "An account with the user name \"ada\" already exists under another email"));
    }

    @Test
    void aNewRowWithTheEmailOfAnAccountWithoutAProfileJoinsThatAccount() {
        PlannedRow row = plan("UNI/005,Kemi,Ade,kemi@uni.edu,,,,Academic,,,,,,,2020-01-01,,,,\n").get(0);
        assertThat(row.action()).isEqualTo(Action.NEW);
        assertThat(row.existingAccount()).isSameAs(looseUser);
        assertThat(row.changes()).containsExactly("Joins the existing account kemi");
    }

    @Test
    void anUpdateRowKeepsOnlyTheFilledInChangedCells() {
        PlannedRow row = plan("UNI/001,,,ada@uni.edu,,,,,,REG,Lecturer I,,3,,,,,,\n").get(0);

        assertThat(row.errors()).isEmpty();
        assertThat(row.action()).isEqualTo(Action.UPDATE);
        assertThat(row.name()).isEqualTo("Ada Obi");
        assertThat(row.changes()).containsExactly("Unit", "Designation", "Grade step");
        assertThat(row.values()).containsOnlyKeys(ImportColumn.UNIT, ImportColumn.DESIGNATION, ImportColumn.GRADE_STEP);
    }

    @Test
    void anUpdateRowThatChangesNothingIsUnchanged() {
        PlannedRow row = plan("UNI/001,Ada,Obi,ADA@uni.edu,,,1985-03-14,academic,,ict,,,,,,,,,\n").get(0);
        assertThat(row.action()).isEqualTo(Action.UNCHANGED);
        assertThat(row.changes()).isEmpty();
    }

    @Test
    void gradesAreCheckedAgainstTheSalaryScale() {
        Set<String> scales = Set.of("8/1", "8/2", "8/3", "9/1");
        assertThat(plan("UNI/001,,,,,,,,,,,9,,,,,,,\n", scales).get(0).errors())
                .containsExactly(new CellError("Grade level", "Unknown grade: level 9 step 2 is not on the salary scale"));
        assertThat(plan("UNI/001,,,,,,,,,,,GL 08,3,,,,,,\n", scales).get(0).action()).isEqualTo(Action.UPDATE);
        assertThat(plan("UNI/002,Bola,Bello,bola@uni.edu,,,,Academic,,,,8,,,2020-01-01,,,,\n", scales).get(0).errors())
                .containsExactly(new CellError("Grade step", "Give both the grade level and the step"));
    }

    @Test
    void datesAreCheckedForSense() {
        PlannedRow row = plan("UNI/002,Bola,Bello,bola@uni.edu,,,2020-01-01,Academic,,,,,,1999-05-05,2030-01-01,,,,\n").get(0);
        assertThat(row.errors()).containsExactly(
                new CellError("Date of birth", "The staff member would be under 15 years old"),
                new CellError("Date of hire", "More than a year from now"));

        PlannedRow early = plan("UNI/001,,,,,,,,,,,,,1990-01-01,,,,,\n").get(0);
        assertThat(early.errors()).containsExactly(
                new CellError("Date of first appointment", "Too soon after the date of birth (1985-03-14)"));
    }

    @Test
    void acceptsCommonDateForms() {
        assertThat(List.of("1990-03-14", "14/03/1990", "14-3-1990", "14.03.1990", "1990/03/14", "14-Mar-1990",
                "14 March 1990", "1990-03-14 00:00:00"))
                .allSatisfy(s -> assertThat(dob(s)).isEqualTo(LocalDate.of(1990, 3, 14)));
    }

    private LocalDate dob(String date) {
        return plan("UNI/001,,,,,,\"" + date + "\",,,,,,,,,,,,\n").get(0).value(ImportColumn.DATE_OF_BIRTH);
    }
}
