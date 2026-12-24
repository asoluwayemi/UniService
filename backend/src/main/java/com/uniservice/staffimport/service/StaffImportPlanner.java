package com.uniservice.staffimport.service;

import com.uniservice.auth.entity.User;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.*;
import com.uniservice.staffimport.service.StaffImportCsv.SourceRow;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;

import static com.uniservice.staffimport.service.ImportColumn.*;

/**
 * Checks every row of an upload against the current records and decides what it would do: create a new staff
 * member, update an existing one (only the cells that are filled in), change nothing, or nothing at all because
 * of problems, each listed against its cell. Saves nothing.
 */
public final class StaffImportPlanner {

    public enum Action { NEW, UPDATE, UNCHANGED, ERROR }

    public record CellError(String column, String message) {}

    /** What the planner needs to know about the current records. */
    public record Lookups(Collection<StaffProfile> staff, Collection<User> users, Collection<OrgUnit> activeUnits,
                          Set<String> salaryScales, LocalDate today) {}

    /** One row's verdict, with the parsed values the import will save. */
    public static final class PlannedRow {
        private final int rowNumber;
        private final String staffNumber;
        private String name;
        private Action action;
        private StaffProfile existing;
        private User existingAccount;
        private final Map<ImportColumn, Object> values = new EnumMap<>(ImportColumn.class);
        private final List<String> changes = new ArrayList<>();
        private final List<CellError> errors = new ArrayList<>();

        PlannedRow(int rowNumber, String staffNumber) {
            this.rowNumber = rowNumber;
            this.staffNumber = staffNumber;
        }

        public int rowNumber() { return rowNumber; }
        public String staffNumber() { return staffNumber; }
        public String name() { return name; }
        public Action action() { return action; }
        /** The profile an update row changes. */
        public StaffProfile existing() { return existing; }
        /** For a new row: an account with this email that has no staff profile yet, which the profile joins. */
        public User existingAccount() { return existingAccount; }
        public Map<ImportColumn, Object> values() { return values; }
        public List<String> changes() { return changes; }
        public List<CellError> errors() { return errors; }
        @SuppressWarnings("unchecked")
        public <T> T value(ImportColumn column) { return (T) values.get(column); }
        public boolean has(ImportColumn column) { return values.containsKey(column); }

        void error(ImportColumn column, String message) {
            errors.add(new CellError(column == null ? "" : column.label(), message));
        }
    }

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("uuuu-M-d"), DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("d-M-uuuu"), DateTimeFormatter.ofPattern("d.M.uuuu"),
            DateTimeFormatter.ofPattern("uuuu/M/d"), DateTimeFormatter.ofPattern("d-MMM-uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH), DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH))
            .stream().map(f -> f.withResolverStyle(ResolverStyle.STRICT)).toList();

    private static final List<ImportColumn> REQUIRED_FOR_NEW =
            List.of(FIRST_NAME, LAST_NAME, EMAIL, STAFF_CATEGORY, DATE_OF_HIRE);

    private final Map<String, StaffProfile> staffByNumber = new HashMap<>();
    private final Map<Long, StaffProfile> staffByUserId = new HashMap<>();
    private final Map<String, User> usersByEmail = new HashMap<>();
    private final Map<String, User> usersByUsername = new HashMap<>();
    private final Map<String, OrgUnit> unitsByCode = new HashMap<>();
    private final Map<String, List<OrgUnit>> unitsByName = new HashMap<>();
    private final Set<String> salaryScales;
    private final LocalDate today;

    public StaffImportPlanner(Lookups lookups) {
        for (StaffProfile p : lookups.staff()) {
            staffByNumber.put(key(p.getStaffNumber()), p);
            if (p.getUser() != null) staffByUserId.put(p.getUser().getId(), p);
        }
        for (User u : lookups.users()) {
            if (u.getEmail() != null) usersByEmail.put(key(u.getEmail()), u);
            if (u.getUsername() != null) usersByUsername.put(key(u.getUsername()), u);
        }
        for (OrgUnit unit : lookups.activeUnits()) {
            if (unit.getCode() != null) unitsByCode.put(key(unit.getCode()), unit);
            if (unit.getName() != null) unitsByName.computeIfAbsent(key(unit.getName()), k -> new ArrayList<>()).add(unit);
        }
        salaryScales = lookups.salaryScales();
        today = lookups.today();
    }

    public static String scaleKey(int level, int step) {
        return level + "/" + step;
    }

    public List<PlannedRow> plan(List<SourceRow> rows) {
        Map<String, Integer> numbersSeen = new HashMap<>();
        Map<String, Integer> emailsSeen = new HashMap<>();
        List<PlannedRow> planned = new ArrayList<>(rows.size());
        for (SourceRow row : rows) {
            planned.add(planRow(row, numbersSeen, emailsSeen));
        }
        return planned;
    }

    private PlannedRow planRow(SourceRow row, Map<String, Integer> numbersSeen, Map<String, Integer> emailsSeen) {
        String number = row.get(STAFF_NUMBER);
        PlannedRow p = new PlannedRow(row.rowNumber(), number);

        if (number == null) {
            p.error(STAFF_NUMBER, "Staff number is missing");
        } else if (number.length() > STAFF_NUMBER.maxLength()) {
            p.error(STAFF_NUMBER, "Too long: at most " + STAFF_NUMBER.maxLength() + " characters");
        } else {
            Integer earlier = numbersSeen.putIfAbsent(key(number), row.rowNumber());
            if (earlier != null) p.error(STAFF_NUMBER, "Same staff number as row " + earlier);
            p.existing = staffByNumber.get(key(number));
        }
        boolean isNew = p.existing == null;

        // text cells
        for (ImportColumn c : List.of(FIRST_NAME, LAST_NAME, PHONE, DESIGNATION, BANK_NAME, BANK_ACCOUNT_NAME, BANK_ACCOUNT_NUMBER)) {
            String v = row.get(c);
            if (v == null) continue;
            if (v.length() > c.maxLength()) p.error(c, "Too long: at most " + c.maxLength() + " characters");
            else p.values.put(c, v);
        }
        if (p.has(BANK_ACCOUNT_NUMBER) && !p.<String>value(BANK_ACCOUNT_NUMBER).matches("[0-9 -]+")) {
            p.values.remove(BANK_ACCOUNT_NUMBER);
            p.error(BANK_ACCOUNT_NUMBER, "Use digits only");
        }
        if (p.has(PHONE) && !p.<String>value(PHONE).matches("[0-9+() -]{5,30}")) {
            p.values.remove(PHONE);
            p.error(PHONE, "Not a phone number: use digits, spaces and an optional leading +");
        }

        checkEmail(row, p, emailsSeen);

        parseChoice(row, p, GENDER, Gender.class, Map.of("M", Gender.MALE, "F", Gender.FEMALE));
        parseChoice(row, p, STAFF_CATEGORY, StaffCategory.class, Map.of("NONACADEMIC", StaffCategory.NON_ACADEMIC,
                "NON_TEACHING", StaffCategory.NON_ACADEMIC, "TEACHING", StaffCategory.ACADEMIC));
        parseChoice(row, p, EMPLOYMENT_TYPE, EmploymentType.class, Map.of("FULLTIME", EmploymentType.FULL_TIME,
                "PARTTIME", EmploymentType.PART_TIME, "PERMANENT", EmploymentType.FULL_TIME));
        parseChoice(row, p, EMPLOYMENT_STATUS, EmploymentStatus.class, Map.of("ONLEAVE", EmploymentStatus.ON_LEAVE,
                "LEFT", EmploymentStatus.SEPARATED, "RETIRED", EmploymentStatus.SEPARATED));

        for (ImportColumn c : List.of(DATE_OF_BIRTH, DATE_OF_FIRST_APPOINTMENT, DATE_OF_HIRE)) parseDate(row, p, c);
        checkDates(p);

        parseUnit(row, p);
        parseGrade(row, p);

        if (isNew) {
            for (ImportColumn c : REQUIRED_FOR_NEW) {
                if (row.get(c) == null) p.error(c, "Needed for a new staff member");
            }
            boolean gradeLevel = row.get(GRADE_LEVEL) != null, gradeStep = row.get(GRADE_STEP) != null;
            if (gradeLevel != gradeStep) p.error(gradeLevel ? GRADE_STEP : GRADE_LEVEL, "Give both the grade level and the step");
            if (p.existingAccount == null && number != null && usersByUsername.containsKey(key(number))) {
                p.error(STAFF_NUMBER, "An account with the user name \"" + number + "\" already exists under another email");
            }
        }

        p.name = displayName(p);
        if (!p.errors.isEmpty()) {
            p.action = Action.ERROR;
        } else if (isNew) {
            p.action = Action.NEW;
            if (p.existingAccount != null) p.changes.add("Joins the existing account " + p.existingAccount.getUsername());
        } else {
            collectChanges(p);
            p.action = p.changes.isEmpty() ? Action.UNCHANGED : Action.UPDATE;
        }
        return p;
    }

    private void checkEmail(SourceRow row, PlannedRow p, Map<String, Integer> emailsSeen) {
        String email = row.get(EMAIL);
        if (email == null) return;
        if (email.length() > EMAIL.maxLength()) {
            p.error(EMAIL, "Too long: at most " + EMAIL.maxLength() + " characters");
            return;
        }
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            p.error(EMAIL, "Not an email address");
            return;
        }
        Integer earlier = emailsSeen.putIfAbsent(key(email), p.rowNumber);
        if (earlier != null) {
            p.error(EMAIL, "Same email as row " + earlier);
            return;
        }
        User owner = usersByEmail.get(key(email));
        if (owner != null) {
            User own = p.existing == null ? null : p.existing.getUser();
            if (own != null && own.getId().equals(owner.getId())) {
                // the staff member's own email
            } else if (p.existing == null && !staffByUserId.containsKey(owner.getId())) {
                p.existingAccount = owner;
            } else {
                StaffProfile holder = staffByUserId.get(owner.getId());
                p.error(EMAIL, holder != null
                        ? "Already used by staff number " + holder.getStaffNumber()
                        : "Already used by the account " + owner.getUsername());
                return;
            }
        }
        p.values.put(EMAIL, email);
    }

    private <E extends Enum<E>> void parseChoice(SourceRow row, PlannedRow p, ImportColumn column, Class<E> type,
                                                Map<String, E> aliases) {
        String raw = row.get(column);
        if (raw == null) return;
        String norm = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        E value = aliases.get(norm);
        if (value == null) value = aliases.get(norm.replace("_", ""));
        if (value == null) {
            for (E e : type.getEnumConstants()) if (e.name().equals(norm)) value = e;
        }
        if (value == null) {
            p.error(column, "\"" + raw + "\" is not allowed. Use one of: " + String.join(", ",
                    Arrays.stream(type.getEnumConstants()).map(StaffImportPlanner::choiceLabel).toList()));
        } else {
            p.values.put(column, value);
        }
    }

    /** ACADEMIC → Academic, NON_ACADEMIC → Non-academic. */
    public static String choiceLabel(Enum<?> e) {
        String s = e.name().toLowerCase(Locale.ROOT).replace('_', e.name().startsWith("NON_") ? '-' : ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void parseDate(SourceRow row, PlannedRow p, ImportColumn column) {
        String raw = row.get(column);
        if (raw == null) return;
        LocalDate date = parseDate(raw);
        if (date == null) {
            p.error(column, "\"" + raw + "\" is not a date. Use YYYY-MM-DD, for example 1985-03-14");
        } else if (date.getYear() < 1900) {
            p.error(column, "The year " + date.getYear() + " is too early");
        } else {
            p.values.put(column, date);
        }
    }

    static LocalDate parseDate(String raw) {
        String s = raw.trim();
        // a spreadsheet date-time such as 1985-03-14 00:00:00
        if (s.matches("\\d{4}-\\d{1,2}-\\d{1,2}[ T].*")) s = s.substring(0, s.indexOf(s.contains("T") ? 'T' : ' '));
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // try the next format
            }
        }
        return null;
    }

    private void checkDates(PlannedRow p) {
        LocalDate birth = p.value(DATE_OF_BIRTH);
        if (birth == null && p.existing != null) birth = p.existing.getDateOfBirth();
        if (p.has(DATE_OF_BIRTH)) {
            if (!birth.isBefore(today.minusYears(15))) {
                p.values.remove(DATE_OF_BIRTH);
                p.error(DATE_OF_BIRTH, "The staff member would be under 15 years old");
                birth = null;
            } else if (birth.isBefore(today.minusYears(100))) {
                p.values.remove(DATE_OF_BIRTH);
                p.error(DATE_OF_BIRTH, "The staff member would be over 100 years old");
                birth = null;
            }
        }
        for (ImportColumn c : List.of(DATE_OF_FIRST_APPOINTMENT, DATE_OF_HIRE)) {
            LocalDate d = p.value(c);
            if (d == null) continue;
            if (d.isAfter(today.plusYears(1))) {
                p.values.remove(c);
                p.error(c, "More than a year from now");
            } else if (birth != null && !d.isAfter(birth.plusYears(14))) {
                p.values.remove(c);
                p.error(c, "Too soon after the date of birth (" + birth + ")");
            }
        }
    }

    private void parseUnit(SourceRow row, PlannedRow p) {
        String raw = row.get(UNIT);
        if (raw == null) return;
        OrgUnit unit = unitsByCode.get(key(raw));
        if (unit == null) {
            List<OrgUnit> named = unitsByName.getOrDefault(key(raw), List.of());
            if (named.size() > 1) {
                p.error(UNIT, "Several units are called \"" + raw + "\". Use the unit code instead");
                return;
            }
            unit = named.isEmpty() ? null : named.get(0);
        }
        if (unit == null) p.error(UNIT, "Unknown unit \"" + raw + "\". Use a unit code or name from Organisation");
        else p.values.put(UNIT, unit);
    }

    private void parseGrade(SourceRow row, PlannedRow p) {
        Integer level = parseWhole(row, p, GRADE_LEVEL, 1, 17);
        Integer step = parseWhole(row, p, GRADE_STEP, 1, 15);
        if (level == null && step == null) return;
        Integer fullLevel = level != null ? level : p.existing != null ? p.existing.getGradeLevel() : null;
        Integer fullStep = step != null ? step : p.existing != null ? p.existing.getGradeStep() : null;
        if (fullLevel != null && fullStep != null && !salaryScales.isEmpty()
                && !salaryScales.contains(scaleKey(fullLevel, fullStep))) {
            p.values.remove(GRADE_LEVEL);
            p.values.remove(GRADE_STEP);
            p.error(level != null ? GRADE_LEVEL : GRADE_STEP,
                    "Unknown grade: level " + fullLevel + " step " + fullStep + " is not on the salary scale");
        }
    }

    private Integer parseWhole(SourceRow row, PlannedRow p, ImportColumn column, int min, int max) {
        String raw = row.get(column);
        if (raw == null) return null;
        String digits = raw.trim().replaceFirst("(?i)^(gl|grade|step)\\s*", "").replaceFirst("\\.0+$", "");
        int value;
        try {
            value = Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            p.error(column, "\"" + raw + "\" is not a whole number");
            return null;
        }
        if (value < min || value > max) {
            p.error(column, "Must be between " + min + " and " + max);
            return null;
        }
        p.values.put(column, value);
        return value;
    }

    private void collectChanges(PlannedRow p) {
        StaffProfile s = p.existing;
        User u = s.getUser();
        diff(p, FIRST_NAME, u == null ? null : u.getFirstName());
        diff(p, LAST_NAME, u == null ? null : u.getLastName());
        diff(p, EMAIL, u == null ? null : u.getEmail());
        diff(p, PHONE, s.getPhone());
        diff(p, GENDER, s.getGender());
        diff(p, DATE_OF_BIRTH, s.getDateOfBirth());
        diff(p, STAFF_CATEGORY, s.getCategory());
        diff(p, EMPLOYMENT_TYPE, s.getEmploymentType());
        diff(p, UNIT, s.getOrgUnit());
        diff(p, DESIGNATION, s.getDesignation());
        diff(p, GRADE_LEVEL, s.getGradeLevel());
        diff(p, GRADE_STEP, s.getGradeStep());
        diff(p, DATE_OF_FIRST_APPOINTMENT, s.getDateOfFirstAppointment());
        diff(p, DATE_OF_HIRE, s.getDateOfHire());
        diff(p, EMPLOYMENT_STATUS, s.getEmploymentStatus());
        diff(p, BANK_NAME, s.getBankName());
        diff(p, BANK_ACCOUNT_NAME, s.getBankAccountName());
        diff(p, BANK_ACCOUNT_NUMBER, s.getBankAccountNumber());
    }

    private static void diff(PlannedRow p, ImportColumn column, Object current) {
        Object incoming = p.values.get(column);
        if (incoming == null) return;
        boolean same = incoming instanceof OrgUnit unit
                ? current instanceof OrgUnit cu && Objects.equals(unit.getId(), cu.getId())
                : incoming instanceof String str && current instanceof String cs
                        ? (column == EMAIL ? str.equalsIgnoreCase(cs) : str.equals(cs)) : incoming.equals(current);
        if (same) p.values.remove(column);
        else p.changes.add(column.label());
    }

    private static String displayName(PlannedRow p) {
        String first = p.value(FIRST_NAME), last = p.value(LAST_NAME);
        if (first == null && last == null && p.existing != null && p.existing.getUser() != null) {
            first = p.existing.getUser().getFirstName();
            last = p.existing.getUser().getLastName();
        }
        String name = ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
        return name.isEmpty() ? null : name;
    }

    private static String key(String s) {
        return s.trim().toLowerCase(Locale.ROOT);
    }
}
