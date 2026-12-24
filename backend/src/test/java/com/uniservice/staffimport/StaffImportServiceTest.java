package com.uniservice.staffimport;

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
import com.uniservice.staffimport.dto.StaffImportDtos.Preview;
import com.uniservice.staffimport.dto.StaffImportDtos.Summary;
import com.uniservice.staffimport.entity.StaffImport;
import com.uniservice.staffimport.entity.StaffImportMode;
import com.uniservice.staffimport.entity.StaffImportStatus;
import com.uniservice.staffimport.repository.StaffImportRepository;
import com.uniservice.staffimport.service.StaffImportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

import static com.uniservice.staffimport.StaffImportPlannerTest.HEADER;
import static com.uniservice.staffimport.StaffImportPlannerTest.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StaffImportServiceTest {

    @Mock private StaffImportRepository imports;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private RoleRepository roles;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private SalaryScaleRepository salaryScales;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private RoleSyncService roleSync;
    @Mock private PasswordResetService passwordReset;

    private StaffImportService service;
    private User hr;
    private User adaUser;
    private StaffProfile ada;
    private OrgUnit ict;
    private Role staffRole;
    private final Map<Long, StaffImport> saved = new HashMap<>();

    private static final String VALID_NEW = "UNI/002,Bola,Bello,bola@uni.edu,,F,1990-03-14,Non-academic,,ICT,"
            + "Clerical Officer,5,1,2019-02-01,2019-02-01,,First Bank,Bola Bello,0123456789\n";
    private static final String VALID_UPDATE = "UNI/001,,,ada.obi@uni.edu,,,,,,,Senior Lecturer,,,,,,,,\n";
    private static final String BAD_ROW = "UNI/003,Chi,,,,,,,,,,,,,,,,,\n";

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-24T09:00:00Z"), ZoneOffset.UTC);
        service = new StaffImportService(imports, staffProfiles, users, roles, orgUnits, salaryScales,
                passwordEncoder, roleSync, passwordReset, clock);
        hr = user(9L, "hr", "hr@uni.edu", "Hauwa", "Rufai");
        adaUser = user(1L, "ada", "ada@uni.edu", "Ada", "Obi");
        ict = OrgUnit.builder().name("ICT Centre").code("ICT").status(OrgUnitStatus.ACTIVE).build();
        ict.setId(10L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UNI/001").category(StaffCategory.ACADEMIC)
                .employmentType(EmploymentType.FULL_TIME).dateOfHire(LocalDate.of(2015, 1, 5))
                .designation("Lecturer I").gradeLevel(9).gradeStep(1).bankName("Zenith").build();
        ada.setId(100L);
        staffRole = new Role();
        staffRole.setName("STAFF");

        when(staffProfiles.findAll()).thenReturn(List.of(ada));
        when(users.findAll()).thenReturn(List.of(hr, adaUser));
        when(orgUnits.findByStatus(OrgUnitStatus.ACTIVE)).thenReturn(List.of(ict));
        when(salaryScales.findAll()).thenReturn(List.of());
        when(roles.findByName("STAFF")).thenReturn(Optional.of(staffRole));
        when(passwordEncoder.encode(anyString())).thenReturn("{hash}");
        when(passwordReset.available()).thenReturn(true);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(staffProfiles.save(any(StaffProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(imports.save(any(StaffImport.class))).thenAnswer(inv -> {
            StaffImport i = inv.getArgument(0);
            if (i.getId() == null) i.setId(500L + saved.size());
            saved.put(i.getId(), i);
            return i;
        });
        when(imports.findById(any())).thenAnswer(inv -> Optional.ofNullable(saved.get(inv.<Long>getArgument(0))));
        when(imports.findTop100ByOrderByCreatedAtDesc()).thenAnswer(inv -> new ArrayList<>(saved.values()));
    }

    private Preview upload(String rows) {
        return service.preview(new MockMultipartFile("file", "C:\\Users\\hr\\staff.csv", "text/csv",
                (HEADER + rows).getBytes(StandardCharsets.UTF_8)), hr);
    }

    @Test
    void previewMarksRowsAndSavesNothingButTheUpload() {
        Preview preview = upload(VALID_NEW + VALID_UPDATE + BAD_ROW);

        assertThat(preview.fileName()).isEqualTo("staff.csv");
        assertThat(preview.totalRows()).isEqualTo(3);
        assertThat(preview.newRows()).isEqualTo(1);
        assertThat(preview.updateRows()).isEqualTo(1);
        assertThat(preview.errorRows()).isEqualTo(1);
        assertThat(preview.setPasswordLinksAvailable()).isTrue();
        assertThat(preview.rows()).extracting(r -> r.action()).containsExactly("NEW", "UPDATE", "ERROR");
        assertThat(preview.rows().get(1).changes()).containsExactly("Email", "Designation");
        assertThat(preview.rows().get(2).errors()).hasSize(4);

        verify(users, never()).save(any());
        verify(staffProfiles, never()).save(any());
        StaffImport batch = saved.get(preview.id());
        assertThat(batch.getStatus()).isEqualTo(StaffImportStatus.PREVIEWED);
        assertThat(batch.getUploadedBy()).isSameAs(hr);
        assertThat(batch.getFileContent()).isNotEmpty();
        assertThat(batch.getErrorReport()).contains("4,UNI/003,Chi,Last name,Needed for a new staff member");
    }

    @Test
    void allOrNothingRefusesWhenAnyRowHasProblems() {
        Preview preview = upload(VALID_NEW + BAD_ROW);

        assertThatThrownBy(() -> service.apply(preview.id(), StaffImportMode.ALL_OR_NOTHING, hr))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("1 row has problems, so nothing was imported");
        verify(users, never()).save(any());
        verify(staffProfiles, never()).save(any());
        assertThat(saved.get(preview.id()).getStatus()).isEqualTo(StaffImportStatus.PREVIEWED);
    }

    @Test
    void allOrNothingImportsAValidFile() {
        Preview preview = upload(VALID_NEW + VALID_UPDATE);

        StaffImportService.Applied applied = service.apply(preview.id(), StaffImportMode.ALL_OR_NOTHING, hr);

        assertThat(applied.summary().createdCount()).isEqualTo(1);
        assertThat(applied.summary().updatedCount()).isEqualTo(1);
        assertThat(applied.summary().skippedCount()).isZero();
        assertThat(applied.newAccountEmails()).containsExactly("bola@uni.edu");
    }

    @Test
    void newRowsCreateAnAccountAndProfileTheWayAddingStaffDoes() {
        Preview preview = upload(VALID_NEW);
        service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr);

        ArgumentCaptor<User> account = ArgumentCaptor.forClass(User.class);
        verify(users).save(account.capture());
        assertThat(account.getValue().getUsername()).isEqualTo("UNI/002");
        assertThat(account.getValue().getEmail()).isEqualTo("bola@uni.edu");
        assertThat(account.getValue().getRoles()).containsExactly(staffRole);
        assertThat(account.getValue().isEnabled()).isTrue();
        assertThat(account.getValue().getPasswordHash()).isEqualTo("{hash}");

        ArgumentCaptor<StaffProfile> profile = ArgumentCaptor.forClass(StaffProfile.class);
        verify(staffProfiles).save(profile.capture());
        StaffProfile p = profile.getValue();
        assertThat(p.getUser()).isSameAs(account.getValue());
        assertThat(p.getStaffNumber()).isEqualTo("UNI/002");
        assertThat(p.getCategory()).isEqualTo(StaffCategory.NON_ACADEMIC);
        assertThat(p.getEmploymentType()).isEqualTo(EmploymentType.FULL_TIME);
        assertThat(p.getEmploymentStatus()).isEqualTo(EmploymentStatus.ACTIVE);
        assertThat(p.getOrgUnit()).isSameAs(ict);
        assertThat(p.getGender()).isEqualTo(Gender.FEMALE);
        assertThat(p.getGradeLevel()).isEqualTo(5);
        assertThat(p.getBankAccountNumber()).isEqualTo("0123456789");
        verify(roleSync).syncHrStaffRole(p);
    }

    @Test
    void updateRowsChangeOnlyTheFilledInColumns() {
        Preview preview = upload(VALID_UPDATE);
        service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr);

        assertThat(adaUser.getEmail()).isEqualTo("ada.obi@uni.edu");
        assertThat(adaUser.getFirstName()).isEqualTo("Ada");
        assertThat(ada.getDesignation()).isEqualTo("Senior Lecturer");
        assertThat(ada.getGradeLevel()).isEqualTo(9);
        assertThat(ada.getBankName()).isEqualTo("Zenith");
        assertThat(ada.getCategory()).isEqualTo(StaffCategory.ACADEMIC);
        verify(users).save(adaUser);
        verify(staffProfiles).save(ada);
    }

    @Test
    void skipErrorsImportsTheValidRowsAndKeepsTheReport() {
        Preview preview = upload(VALID_NEW + BAD_ROW);

        StaffImportService.Applied applied = service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr);
        Summary s = applied.summary();

        assertThat(s.status()).isEqualTo(StaffImportStatus.IMPORTED);
        assertThat(s.mode()).isEqualTo(StaffImportMode.SKIP_ERRORS);
        assertThat(s.createdCount()).isEqualTo(1);
        assertThat(s.skippedCount()).isEqualTo(1);
        assertThat(s.linksSent()).isEqualTo(1);
        assertThat(s.importedBy()).isEqualTo("Hauwa Rufai");
        assertThat(s.hasErrorReport()).isTrue();
        StaffImport batch = saved.get(preview.id());
        assertThat(batch.getFileContent()).as("the upload is not kept after import").isNull();

        StaffImportService.ErrorReport report = service.errorReport(preview.id());
        assertThat(report.fileName()).isEqualTo("staff-problems.csv");
        assertThat(new String(report.content(), StandardCharsets.UTF_8)).contains("UNI/003");

        assertThatThrownBy(() -> service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr))
                .hasMessageContaining("already been imported");
    }

    @Test
    void setPasswordLinksGoOnlyToNewAccountsAndOnlyWhenEmailIsSetUp() {
        service.sendSetPasswordLinks(List.of("bola@uni.edu"));
        verify(passwordReset).requestReset("bola@uni.edu");

        when(passwordReset.available()).thenReturn(false);
        Preview preview = upload(VALID_NEW);
        StaffImportService.Applied applied = service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr);
        assertThat(applied.newAccountEmails()).isEmpty();
        assertThat(applied.summary().linksSent()).isZero();
    }

    @Test
    void aFileWithNothingToSaveIsRefused() {
        Preview preview = upload(BAD_ROW);
        assertThatThrownBy(() -> service.apply(preview.id(), StaffImportMode.SKIP_ERRORS, hr))
                .hasMessageContaining("nothing to import");
    }

    @Test
    void historyLeavesOutDiscardedUploadsAndANewUploadReplacesAnOldPreview() {
        Preview first = upload(VALID_NEW);
        Preview second = upload(VALID_UPDATE);

        assertThat(saved.get(first.id()).getStatus()).isEqualTo(StaffImportStatus.DISCARDED);
        assertThat(saved.get(first.id()).getFileContent()).isNull();
        assertThat(service.history()).extracting(Summary::id).containsExactly(second.id());

        service.discard(second.id());
        assertThat(service.history()).isEmpty();
        assertThatThrownBy(() -> service.discard(second.id())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anUploadWithNoProblemsHasNoReport() {
        Preview preview = upload(VALID_NEW);
        assertThatThrownBy(() -> service.errorReport(preview.id())).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.preview(new MockMultipartFile("file", new byte[0]), hr))
                .hasMessageContaining("Choose a CSV file");
    }
}
