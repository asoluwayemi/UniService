package com.uniservice.letters;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.letters.dto.LetterDtos.*;
import com.uniservice.letters.entity.*;
import com.uniservice.letters.repository.IssuedLetterRepository;
import com.uniservice.letters.repository.LetterRequestRepository;
import com.uniservice.letters.repository.LetterTemplateRepository;
import com.uniservice.letters.service.LetterService;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.*;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LetterServiceTest {

    @Mock private LetterTemplateRepository templates;
    @Mock private IssuedLetterRepository letters;
    @Mock private LetterRequestRepository requests;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private BrandingService branding;
    @Mock private NotificationService notifications;

    private LetterService service;
    private User staffUser;
    private User hr;
    private StaffProfile staff;
    private LetterTemplate intro;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-18T09:00:00Z"), ZoneId.of("Africa/Lagos"));
        MailProperties mail = new MailProperties();
        mail.setAppUrl("https://theuniservice.com/");
        service = new LetterService(templates, letters, requests, staffProfiles, users, branding, notifications, mail, clock);

        lenient().when(branding.branding()).thenReturn(new Branding("University of Ibadan", "UI", null, "#0f766e",
                null, null, null, null));
        staffUser = User.builder().username("ada@uni.edu").firstName("Ada").lastName("Obi").build();
        staffUser.setId(5L);
        hr = User.builder().username("hr@uni.edu").firstName("Hauwa").lastName("Bello").build();
        hr.setId(9L);
        OrgUnit dept = OrgUnit.builder().name("Department of Physics").build();
        staff = StaffProfile.builder().user(staffUser).staffNumber("UI/1234").designation("Senior Lecturer").orgUnit(dept)
                .employmentType(EmploymentType.FULL_TIME).employmentStatus(EmploymentStatus.ACTIVE)
                .dateOfHire(LocalDate.of(2015, 3, 2)).gradeLevel(12).build();
        staff.setId(10L);
        intro = LetterTemplate.builder().code("INTRODUCTION").name("Letter of introduction").heading("LETTER OF INTRODUCTION")
                .addressee("To whom it may concern")
                .body("This is to introduce {{staffName}}, {{designation}} in {{department}}, since {{dateOfFirstAppointment}}.\n\nPurpose: {{purpose}}. Step {{gradeStep}}.")
                .selfService(true).build();
        intro.setId(3L);
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(staff));
        lenient().when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(staff));
        lenient().when(templates.findById(3L)).thenReturn(Optional.of(intro));
        lenient().when(letters.save(any())).thenAnswer(inv -> { IssuedLetter l = inv.getArgument(0); l.setId(77L); return l; });
        lenient().when(requests.save(any())).thenAnswer(inv -> { LetterRequest r = inv.getArgument(0); r.setId(40L); return r; });
    }

    @Test
    void previewFillsTheTemplateFromTheStaffRecordAndListsWhatIsMissing() {
        Preview p = service.preview(new PreviewRequest(10L, 3L, null, null, "a visa application"));

        assertThat(p.addressee()).isEqualTo("To whom it may concern");
        assertThat(p.body()).startsWith("This is to introduce Ada Obi, Senior Lecturer in Department of Physics, since 2 March 2015.")
                .contains("Purpose: a visa application.")
                .contains("Step {{gradeStep}}.");
        assertThat(p.missing()).containsExactly("gradeStep");
    }

    @Test
    void previewUsesTheStaffRequestsPurposeAndAddressee() {
        LetterRequest r = LetterRequest.builder().staffProfile(staff).template(intro).purpose("opening a bank account")
                .addressee("The Manager\nFirst Bank").build();
        r.setId(40L);
        when(requests.findById(40L)).thenReturn(Optional.of(r));

        Preview p = service.preview(new PreviewRequest(10L, null, 40L, null, null));

        assertThat(p.addressee()).isEqualTo("The Manager\nFirst Bank");
        assertThat(p.body()).contains("Purpose: opening a bank account.");
    }

    @Test
    void issuingGivesAReferenceAndVerificationCodeAndTellsTheStaffMember() {
        when(letters.nextSerial()).thenReturn(7L);

        LetterResponse l = service.issue(issue(null, "Ada Obi is a member of staff."), hr);

        assertThat(l.referenceNo()).isEqualTo("UI/HR/2026/00007");
        assertThat(l.verificationCode()).hasSize(12).matches("[A-HJ-NP-Z2-9]+");
        assertThat(l.issuedBy()).isEqualTo("hr@uni.edu");
        verify(notifications).notify(eq(staffUser), contains("UI/HR/2026/00007"), eq("/my-letters"));
    }

    @Test
    void aLetterWithUnfilledPlaceholdersCannotBeIssued() {
        assertThatThrownBy(() -> service.issue(issue(null, "Step {{gradeStep}}"), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("placeholder");
        verify(letters, never()).save(any());
    }

    @Test
    void issuingAgainstARequestMarksItIssued() {
        when(letters.nextSerial()).thenReturn(1L);
        LetterRequest r = LetterRequest.builder().staffProfile(staff).template(intro).purpose("visa").build();
        r.setId(40L);
        when(requests.findById(40L)).thenReturn(Optional.of(r));

        LetterResponse l = service.issue(issue(40L, "Text"), hr);

        assertThat(r.getStatus()).isEqualTo(LetterRequestStatus.ISSUED);
        assertThat(r.getIssuedLetter().getId()).isEqualTo(l.id());
        assertThat(r.getDecidedBy()).isEqualTo("hr@uni.edu");
    }

    @Test
    void aRequestCannotBeIssuedForSomeoneElseOrTwice() {
        StaffProfile other = StaffProfile.builder().staffNumber("UI/9").build();
        other.setId(11L);
        LetterRequest foreign = LetterRequest.builder().staffProfile(other).template(intro).purpose("x").build();
        foreign.setId(41L);
        when(requests.findById(41L)).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.issue(issue(41L, "Text"), hr)).hasMessageContaining("another member of staff");

        LetterRequest done = LetterRequest.builder().staffProfile(staff).template(intro).purpose("x")
                .status(LetterRequestStatus.ISSUED).build();
        done.setId(42L);
        when(requests.findById(42L)).thenReturn(Optional.of(done));
        assertThatThrownBy(() -> service.issue(issue(42L, "Text"), hr)).hasMessageContaining("already been dealt with");
    }

    @Test
    void staffCanRequestOnlySelfServiceLettersAndOnlyOnceAtATime() {
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        RequestResponse r = service.request(new StaffRequest(3L, "a visa application", null), staffUser);
        assertThat(r.status()).isEqualTo(LetterRequestStatus.REQUESTED);
        verify(notifications).notify(eq(hr), contains("Ada Obi asked for a letter of introduction"), eq("/letters"));

        when(requests.existsByStaffProfileAndTemplate_IdAndStatus(staff, 3L, LetterRequestStatus.REQUESTED)).thenReturn(true);
        assertThatThrownBy(() -> service.request(new StaffRequest(3L, "again", null), staffUser))
                .hasMessageContaining("already have a request");

        LetterTemplate promotion = LetterTemplate.builder().code("PROMOTION").name("Promotion").heading("PROMOTION").body("x").build();
        promotion.setId(4L);
        when(templates.findById(4L)).thenReturn(Optional.of(promotion));
        assertThatThrownBy(() -> service.request(new StaffRequest(4L, "please", null), staffUser))
                .hasMessageContaining("cannot be requested online");
    }

    @Test
    void staffCannotWithdrawOrDownloadSomeoneElsesLetters() {
        User stranger = User.builder().username("x@uni.edu").build();
        StaffProfile strangerProfile = StaffProfile.builder().user(stranger).staffNumber("UI/2").build();
        strangerProfile.setId(12L);
        when(staffProfiles.findByUser(stranger)).thenReturn(Optional.of(strangerProfile));

        LetterRequest r = LetterRequest.builder().staffProfile(staff).template(intro).purpose("x").build();
        r.setId(40L);
        when(requests.findById(40L)).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.cancel(40L, stranger)).isInstanceOf(AccessDeniedException.class);

        when(letters.findById(77L)).thenReturn(Optional.of(letter()));
        assertThatThrownBy(() -> service.myPdf(77L, stranger)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void ownLetterDownloadsAsAPdf() {
        when(letters.findById(77L)).thenReturn(Optional.of(letter()));
        when(branding.logo()).thenThrow(new NoSuchElementException());

        LetterService.NamedPdf pdf = service.myPdf(77L, staffUser);

        assertThat(pdf.fileName()).isEqualTo("UI-HR-2026-00007.pdf");
        assertThat(new String(pdf.bytes(), 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    void verificationNormalisesTheCodeAndReportsRevokedLetters() {
        IssuedLetter l = letter();
        when(letters.findByVerificationCode("ABCDEFGHJKMN")).thenReturn(Optional.of(l));

        Verification ok = service.verify("abcd-efgh-jkmn");
        assertThat(ok.valid()).isTrue();
        assertThat(ok.status()).isEqualTo("VALID");
        assertThat(ok.staffName()).isEqualTo("Ada Obi");
        assertThat(ok.referenceNo()).isEqualTo("UI/HR/2026/00007");

        when(letters.findById(77L)).thenReturn(Optional.of(l));
        service.revoke(77L, new RevokeRequest("Issued in error"), hr);
        Verification revoked = service.verify("ABCDEFGHJKMN");
        assertThat(revoked.valid()).isFalse();
        assertThat(revoked.status()).isEqualTo("REVOKED");

        Verification unknown = service.verify("nope");
        assertThat(unknown.status()).isEqualTo("NOT_FOUND");
        assertThat(unknown.staffName()).isNull();
    }

    @Test
    void aLetterIsRevokedOnce() {
        IssuedLetter l = letter();
        when(letters.findById(77L)).thenReturn(Optional.of(l));
        service.revoke(77L, new RevokeRequest("Issued in error"), hr);
        assertThat(l.getRevokedBy()).isEqualTo("hr@uni.edu");
        assertThatThrownBy(() -> service.revoke(77L, new RevokeRequest("again"), hr)).hasMessageContaining("already been revoked");
    }

    @Test
    void templatesRejectUnknownPlaceholdersAndDuplicateCodes() {
        assertThatThrownBy(() -> service.createTemplate(new TemplateRequest("NEW", "New", "NEW", null,
                "Dear {{staffName}}, your {{salary}}", "Yours faithfully,", false, true)))
                .hasMessageContaining("{{salary}}");

        when(templates.existsByCodeIgnoreCase("INTRODUCTION")).thenReturn(true);
        assertThatThrownBy(() -> service.createTemplate(new TemplateRequest("introduction", "Intro", "X", null,
                "Body", "Yours faithfully,", false, true)))
                .hasMessageContaining("already exists");

        when(templates.save(any())).thenAnswer(inv -> inv.getArgument(0));
        TemplateResponse t = service.createTemplate(new TemplateRequest("salary_letter", "Salary letter", "SALARY", null,
                "Dear {{staffName}}", "Yours sincerely,", true, true));
        assertThat(t.code()).isEqualTo("SALARY_LETTER");
    }

    private IssueRequest issue(Long requestId, String body) {
        return new IssueRequest(10L, 3L, requestId, "LETTER OF INTRODUCTION", "To whom it may concern", body,
                "Yours faithfully,", "Hauwa Bello", "Deputy Registrar (Establishments)");
    }

    private IssuedLetter letter() {
        IssuedLetter l = IssuedLetter.builder().referenceNo("UI/HR/2026/00007").verificationCode("ABCDEFGHJKMN")
                .staffProfile(staff).template(intro).heading("LETTER OF INTRODUCTION").addressee("To whom it may concern")
                .body("Text").closing("Yours faithfully,").signatoryName("Hauwa Bello").signatoryTitle("Registrar")
                .issuedBy("hr@uni.edu").issuedAt(Instant.parse("2026-12-18T09:00:00Z")).build();
        l.setId(77L);
        return l;
    }
}
