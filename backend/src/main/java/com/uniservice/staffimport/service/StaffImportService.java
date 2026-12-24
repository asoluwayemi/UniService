package com.uniservice.staffimport.service;

import com.uniservice.auth.entity.Role;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.RoleRepository;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.auth.service.PasswordResetService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.org.service.RoleSyncService;
import com.uniservice.payroll.repository.SalaryScaleRepository;
import com.uniservice.staff.entity.*;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.staffimport.dto.StaffImportDtos.*;
import com.uniservice.staffimport.entity.StaffImport;
import com.uniservice.staffimport.entity.StaffImportMode;
import com.uniservice.staffimport.entity.StaffImportStatus;
import com.uniservice.staffimport.repository.StaffImportRepository;
import com.uniservice.staffimport.service.StaffImportCsv.ParsedFile;
import com.uniservice.staffimport.service.StaffImportPlanner.Action;
import com.uniservice.staffimport.service.StaffImportPlanner.Lookups;
import com.uniservice.staffimport.service.StaffImportPlanner.PlannedRow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.uniservice.staffimport.service.ImportColumn.*;

/**
 * Bulk staff import. An upload is checked and previewed first (nothing saved but the upload itself); HR then imports
 * it, either all-or-nothing or leaving out the rows with problems. New rows get a staff profile and a sign-in
 * account with the STAFF role, as adding a staff member by hand does. The account's password is random and never
 * shown or stored in the import: the staff member is sent the usual set-a-new-password link by email.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffImportService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StaffImportRepository imports;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final RoleRepository roles;
    private final OrgUnitRepository orgUnits;
    private final SalaryScaleRepository salaryScales;
    private final PasswordEncoder passwordEncoder;
    private final RoleSyncService roleSync;
    private final PasswordResetService passwordReset;
    private final Clock clock;

    public byte[] template() {
        return StaffImportCsv.template();
    }

    @Transactional
    public Preview preview(MultipartFile file, User actor) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose a CSV file to upload.");
        if (file.getSize() > StaffImportCsv.MAX_BYTES) {
            throw new IllegalArgumentException("The file is larger than 5 MB. Split it into smaller files.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ParsedFile parsed = StaffImportCsv.parse(bytes);
        List<PlannedRow> rows = planner().plan(parsed.rows());

        // An earlier upload by the same person that was never imported is dropped, so files are not kept around.
        for (StaffImport old : imports.findTop100ByOrderByCreatedAtDesc()) {
            if (old.getStatus() == StaffImportStatus.PREVIEWED && old.getUploadedBy() != null
                    && Objects.equals(old.getUploadedBy().getId(), actor.getId())) {
                discard(old);
            }
        }

        StaffImport batch = StaffImport.builder()
                .fileName(fileName(file.getOriginalFilename()))
                .status(StaffImportStatus.PREVIEWED)
                .uploadedBy(actor)
                .fileContent(bytes)
                .build();
        batch.setCreatedAt(clock.instant());
        count(batch, rows);
        batch.setErrorReport(errorReport(rows));
        StaffImport saved = imports.save(batch);

        return new Preview(saved.getId(), saved.getFileName(), saved.getTotalRows(), saved.getNewRows(),
                saved.getUpdateRows(), saved.getUnchangedRows(), saved.getErrorRows(), parsed.ignoredHeaders(),
                passwordReset.available(), rows.stream().map(StaffImportService::toRow).toList());
    }

    /** What an import saved, and the new accounts to send a set-password link to once it is committed. */
    public record Applied(Summary summary, List<String> newAccountEmails) {}

    @Transactional
    public Applied apply(Long id, StaffImportMode mode, User actor) {
        StaffImport batch = find(id);
        if (batch.getStatus() != StaffImportStatus.PREVIEWED || batch.getFileContent() == null) {
            throw new IllegalArgumentException("This upload has already been imported or discarded. Upload the file again.");
        }
        // Checked again: records may have changed since the preview.
        List<PlannedRow> rows = planner().plan(StaffImportCsv.parse(batch.getFileContent()).rows());
        long errors = rows.stream().filter(r -> r.action() == Action.ERROR).count();
        if (mode == StaffImportMode.ALL_OR_NOTHING && errors > 0) {
            throw new IllegalArgumentException(errors + (errors == 1 ? " row has" : " rows have")
                    + " problems, so nothing was imported. Fix the file and upload it again, or import only the valid rows.");
        }
        List<PlannedRow> toSave = rows.stream().filter(r -> r.action() == Action.NEW || r.action() == Action.UPDATE).toList();
        if (toSave.isEmpty()) {
            throw new IllegalArgumentException("There is nothing to import: no row would add or change a staff member.");
        }

        Role staffRole = roles.findByName("STAFF").orElseThrow(() -> new IllegalStateException("The STAFF role is missing"));
        List<String> newAccountEmails = new ArrayList<>();
        int created = 0, updated = 0;
        for (PlannedRow row : toSave) {
            if (row.action() == Action.NEW) {
                User account = createProfile(row, staffRole);
                if (account != null) newAccountEmails.add(account.getEmail());
                created++;
            } else {
                updateProfile(row);
                updated++;
            }
        }

        count(batch, rows);
        batch.setMode(mode);
        batch.setStatus(StaffImportStatus.IMPORTED);
        batch.setCreatedCount(created);
        batch.setUpdatedCount(updated);
        batch.setSkippedCount(rows.size() - created - updated);
        batch.setImportedBy(actor);
        batch.setImportedAt(clock.instant());
        batch.setFileContent(null);
        batch.setErrorReport(errorReport(rows));
        boolean sendLinks = passwordReset.available();
        batch.setLinksSent(sendLinks ? newAccountEmails.size() : 0);
        StaffImport saved = imports.save(batch);

        return new Applied(Summary.from(saved), sendLinks ? List.copyOf(newAccountEmails) : List.of());
    }

    @Transactional
    public void discard(Long id) {
        StaffImport batch = find(id);
        if (batch.getStatus() != StaffImportStatus.PREVIEWED) {
            throw new IllegalArgumentException("Only an upload that has not been imported can be discarded.");
        }
        discard(batch);
    }

    @Transactional(readOnly = true)
    public List<Summary> history() {
        return imports.findTop100ByOrderByCreatedAtDesc().stream()
                .filter(i -> i.getStatus() != StaffImportStatus.DISCARDED)
                .map(Summary::from).toList();
    }

    @Transactional(readOnly = true)
    public ErrorReport errorReport(Long id) {
        StaffImport batch = find(id);
        if (batch.getErrorReport() == null || batch.getErrorRows() == 0) {
            throw new NoSuchElementException("This upload has no problems to report.");
        }
        String base = batch.getFileName().replaceFirst("(?i)\\.csv$", "");
        return new ErrorReport(base + "-problems.csv", ("\uFEFF" + batch.getErrorReport()).getBytes(StandardCharsets.UTF_8));
    }

    public record ErrorReport(String fileName, byte[] content) {}

    // ---- saving ----

    /** Creates the staff profile and, unless the email already has an account, the account. Returns a new account. */
    private User createProfile(PlannedRow row, Role staffRole) {
        User account = row.existingAccount();
        User newAccount = null;
        if (account == null) {
            byte[] secret = new byte[32];
            RANDOM.nextBytes(secret);
            newAccount = users.save(User.builder()
                    .username(row.staffNumber())
                    .email(row.value(EMAIL))
                    .firstName(row.value(FIRST_NAME))
                    .lastName(row.value(LAST_NAME))
                    .passwordHash(passwordEncoder.encode(Base64.getUrlEncoder().encodeToString(secret)))
                    .enabled(true)
                    .roles(new HashSet<>(Set.of(staffRole)))
                    .build());
            account = newAccount;
        }
        StaffProfile profile = StaffProfile.builder()
                .user(account)
                .staffNumber(row.staffNumber())
                .category(row.value(STAFF_CATEGORY))
                .employmentType(row.has(EMPLOYMENT_TYPE) ? row.value(EMPLOYMENT_TYPE) : EmploymentType.FULL_TIME)
                .employmentStatus(row.has(EMPLOYMENT_STATUS) ? row.value(EMPLOYMENT_STATUS) : EmploymentStatus.ACTIVE)
                .dateOfHire(row.value(DATE_OF_HIRE))
                .build();
        setProfileFields(profile, row);
        StaffProfile saved = staffProfiles.save(profile);
        roleSync.syncHrStaffRole(saved);
        return newAccount;
    }

    /** Changes only the cells that were filled in (and differ from the record). */
    private void updateProfile(PlannedRow row) {
        StaffProfile profile = row.existing();
        User account = profile.getUser();
        if (account != null && (row.has(FIRST_NAME) || row.has(LAST_NAME) || row.has(EMAIL))) {
            if (row.has(FIRST_NAME)) account.setFirstName(row.value(FIRST_NAME));
            if (row.has(LAST_NAME)) account.setLastName(row.value(LAST_NAME));
            if (row.has(EMAIL)) account.setEmail(row.value(EMAIL));
            users.save(account);
        }
        if (row.has(STAFF_CATEGORY)) profile.setCategory(row.value(STAFF_CATEGORY));
        if (row.has(EMPLOYMENT_TYPE)) profile.setEmploymentType(row.value(EMPLOYMENT_TYPE));
        if (row.has(EMPLOYMENT_STATUS)) profile.setEmploymentStatus(row.value(EMPLOYMENT_STATUS));
        if (row.has(DATE_OF_HIRE)) profile.setDateOfHire(row.value(DATE_OF_HIRE));
        setProfileFields(profile, row);
        StaffProfile saved = staffProfiles.save(profile);
        roleSync.syncHrStaffRole(saved);
    }

    private static void setProfileFields(StaffProfile p, PlannedRow row) {
        if (row.has(PHONE)) p.setPhone(row.value(PHONE));
        if (row.has(GENDER)) p.setGender(row.value(GENDER));
        if (row.has(DATE_OF_BIRTH)) p.setDateOfBirth(row.value(DATE_OF_BIRTH));
        if (row.has(UNIT)) p.setOrgUnit(row.value(UNIT));
        if (row.has(DESIGNATION)) p.setDesignation(row.value(DESIGNATION));
        if (row.has(GRADE_LEVEL)) p.setGradeLevel(row.value(GRADE_LEVEL));
        if (row.has(GRADE_STEP)) p.setGradeStep(row.value(GRADE_STEP));
        if (row.has(DATE_OF_FIRST_APPOINTMENT)) p.setDateOfFirstAppointment(row.value(DATE_OF_FIRST_APPOINTMENT));
        if (row.has(BANK_NAME)) p.setBankName(row.value(BANK_NAME));
        if (row.has(BANK_ACCOUNT_NAME)) p.setBankAccountName(row.value(BANK_ACCOUNT_NAME));
        if (row.has(BANK_ACCOUNT_NUMBER)) p.setBankAccountNumber(row.value(BANK_ACCOUNT_NUMBER));
    }

    /**
     * Sends each new account the usual set-a-new-password email. Called after {@link #apply} has returned, so the
     * accounts are committed first; each link is saved in its own transaction.
     */
    public void sendSetPasswordLinks(List<String> emails) {
        for (String email : emails) {
            try {
                passwordReset.requestReset(email);
            } catch (RuntimeException e) {
                log.warn("Could not send the set-password link to a newly imported staff member: {}", e.getMessage());
            }
        }
    }

    // ---- helpers ----

    private StaffImportPlanner planner() {
        Set<String> scales = salaryScales.findAll().stream()
                .map(s -> StaffImportPlanner.scaleKey(s.getGradeLevel(), s.getGradeStep()))
                .collect(Collectors.toSet());
        List<OrgUnit> units = orgUnits.findByStatus(OrgUnitStatus.ACTIVE);
        return new StaffImportPlanner(new Lookups(staffProfiles.findAll(), users.findAll(), units, scales,
                LocalDate.now(clock)));
    }

    private StaffImport find(Long id) {
        return imports.findById(id).orElseThrow(() -> new NoSuchElementException("Import not found"));
    }

    private void discard(StaffImport batch) {
        batch.setStatus(StaffImportStatus.DISCARDED);
        batch.setFileContent(null);
        imports.save(batch);
    }

    private static void count(StaffImport batch, List<PlannedRow> rows) {
        Map<Action, Long> byAction = rows.stream().collect(Collectors.groupingBy(PlannedRow::action, Collectors.counting()));
        batch.setTotalRows(rows.size());
        batch.setNewRows(byAction.getOrDefault(Action.NEW, 0L).intValue());
        batch.setUpdateRows(byAction.getOrDefault(Action.UPDATE, 0L).intValue());
        batch.setUnchangedRows(byAction.getOrDefault(Action.UNCHANGED, 0L).intValue());
        batch.setErrorRows(byAction.getOrDefault(Action.ERROR, 0L).intValue());
    }

    static String errorReport(List<PlannedRow> rows) {
        StringBuilder sb = new StringBuilder();
        StaffImportCsv.appendRow(sb, List.of("Row", "Staff number", "Name", "Column", "Problem"));
        for (PlannedRow row : rows) {
            for (StaffImportPlanner.CellError e : row.errors()) {
                StaffImportCsv.appendRow(sb, Arrays.asList(String.valueOf(row.rowNumber()), row.staffNumber(),
                        row.name(), e.column(), e.message()));
            }
        }
        return sb.toString();
    }

    private static PreviewRow toRow(PlannedRow r) {
        return new PreviewRow(r.rowNumber(), r.staffNumber(), r.name(), r.action().name(), List.copyOf(r.changes()),
                r.errors().stream().map(e -> new CellProblem(e.column(), e.message())).toList());
    }

    private static String fileName(String original) {
        if (original == null || original.isBlank()) return "staff-import.csv";
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.length() > 200) name = name.substring(name.length() - 200);
        return name.isEmpty() ? "staff-import.csv" : name;
    }
}
