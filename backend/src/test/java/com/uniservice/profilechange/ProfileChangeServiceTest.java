package com.uniservice.profilechange;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.profilechange.dto.ProfileChangeDtos.ChangeRequestResponse;
import com.uniservice.profilechange.dto.ProfileChangeDtos.CreateChangeRequest;
import com.uniservice.profilechange.entity.ChangeStatus;
import com.uniservice.profilechange.entity.ChangeType;
import com.uniservice.profilechange.entity.ProfileChangeRequest;
import com.uniservice.profilechange.repository.ProfileChangeRequestRepository;
import com.uniservice.profilechange.service.ProfileChangeService;
import com.uniservice.staff.entity.Gender;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProfileChangeServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T09:00:00Z");

    @Mock private ProfileChangeRequestRepository requests;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;
    @Mock private com.uniservice.org.repository.OrgUnitRepository orgUnits;

    private ProfileChangeService service;
    private User staffUser;
    private User hrUser;
    private StaffProfile profile;

    @BeforeEach
    void setUp() {
        service = new ProfileChangeService(requests, staffProfiles, users, notifications, new ObjectMapper(),
                Clock.fixed(NOW, ZoneOffset.UTC), orgUnits);
        staffUser = user(1L, "jdoe", "Jane", "Doe");
        hrUser = user(2L, "hr.officer", "Hana", "Reviewer");
        profile = StaffProfile.builder().user(staffUser).staffNumber("CM/PF.1001").bankName("First Bank")
                .bankAccountName("Jane Doe").bankAccountNumber("1234567890").dateOfBirth(LocalDate.of(1980, 3, 4))
                .gender(Gender.FEMALE).build();
        profile.setId(10L);
        when(staffProfiles.findByUser(staffUser)).thenReturn(Optional.of(profile));
        when(requests.save(any(ProfileChangeRequest.class))).thenAnswer(inv -> inv.getArgument(0));
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hrUser));
    }

    private static User user(Long id, String username, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setFirstName(first);
        u.setLastName(last);
        return u;
    }

    private ProfileChangeRequest pending(ChangeType type, String valuesJson, User requestedBy) {
        ProfileChangeRequest r = ProfileChangeRequest.builder().staffProfile(profile).requestedBy(requestedBy)
                .changeType(type).requestedValues(valuesJson).reason("Changed bank").build();
        r.setId(50L);
        when(requests.findById(50L)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void create_storesNormalisedValues_andTellsHr() {
        ChangeRequestResponse r = service.create(staffUser, new CreateChangeRequest(ChangeType.BANK_DETAILS,
                Map.of("bankName", " Access Bank ", "bankAccountName", "Jane Doe", "bankAccountNumber", "0987 654-321"),
                "Moved my salary account"));

        assertThat(r.status()).isEqualTo(ChangeStatus.PENDING);
        assertThat(r.requestedValues()).containsEntry("bankName", "Access Bank").containsEntry("bankAccountNumber", "0987654321");
        assertThat(r.currentValues()).containsEntry("bankAccountNumber", "1234567890");
        verify(notifications).notify(eq(hrUser), contains("Jane Doe asked to change their bank details"), eq("/profile-changes"));
        assertThat(profile.getBankAccountNumber()).as("nothing changes until approved").isEqualTo("1234567890");
    }

    @Test
    void create_rejectsBadValues_unknownFields_noChange_andASecondOpenRequest() {
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.BANK_DETAILS,
                Map.of("bankName", "X", "bankAccountName", "Jane Doe", "bankAccountNumber", "12ab"), "r")))
                .hasMessageContaining("6 to 20 digits");
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.GENDER,
                Map.of("gender", "MALE", "salary", "1000000"), "r")))
                .hasMessageContaining("takes these details");
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.DATE_OF_BIRTH,
                Map.of("dateOfBirth", "2020-01-01"), "r")))
                .hasMessageContaining("does not look right");
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.NIN,
                Map.of("nin", "123"), "r")))
                .hasMessageContaining("11 digits");
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.GENDER,
                Map.of("gender", "female"), "r")))
                .hasMessageContaining("nothing to change");

        when(requests.existsByStaffProfileAndChangeTypeAndStatus(profile, ChangeType.GENDER, ChangeStatus.PENDING)).thenReturn(true);
        assertThatThrownBy(() -> service.create(staffUser, new CreateChangeRequest(ChangeType.GENDER,
                Map.of("gender", "OTHER"), "r")))
                .hasMessageContaining("already have");
        verify(requests, never()).save(any());
    }

    @Test
    void approve_appliesTheChange_keepsTheOldValues_andWarnsTheOwnerAboutBankChanges() {
        ProfileChangeRequest r = pending(ChangeType.BANK_DETAILS,
                "{\"bankName\":\"Access Bank\",\"bankAccountName\":\"Jane Doe\",\"bankAccountNumber\":\"0987654321\"}", staffUser);

        ChangeRequestResponse res = service.approve(50L, hrUser, "Checked against bank letter");

        assertThat(profile.getBankName()).isEqualTo("Access Bank");
        assertThat(profile.getBankAccountNumber()).isEqualTo("0987654321");
        assertThat(res.status()).isEqualTo(ChangeStatus.APPROVED);
        assertThat(res.previousValues()).containsEntry("bankAccountNumber", "1234567890");
        assertThat(r.getReviewedBy()).isEqualTo("hr.officer");
        assertThat(r.getReviewedAt()).isEqualTo(NOW);
        verify(staffProfiles).save(profile);
        verify(notifications).notify(eq(staffUser), contains("bank details were updated"), eq("/staff/me"));
    }

    @Test
    void approve_legalName_updatesTheUserAccount() {
        pending(ChangeType.LEGAL_NAME, "{\"firstName\":\"Jane\",\"lastName\":\"Okafor\"}", staffUser);

        service.approve(50L, hrUser, null);

        assertThat(staffUser.getLastName()).isEqualTo("Okafor");
        verify(users).save(staffUser);
    }

    @Test
    void noOneCanReviewAChangeToTheirOwnRecord_orOneTheyRequested() {
        pending(ChangeType.GENDER, "{\"gender\":\"OTHER\"}", staffUser);
        assertThatThrownBy(() -> service.approve(50L, staffUser, null)).isInstanceOf(AccessDeniedException.class);

        pending(ChangeType.GENDER, "{\"gender\":\"OTHER\"}", hrUser);
        assertThatThrownBy(() -> service.reject(50L, hrUser, "no")).isInstanceOf(AccessDeniedException.class);
        assertThat(profile.getGender()).isEqualTo(Gender.FEMALE);
    }

    @Test
    void reject_needsAReason_andTellsTheOwner() {
        ProfileChangeRequest r = pending(ChangeType.GENDER, "{\"gender\":\"OTHER\"}", staffUser);

        assertThatThrownBy(() -> service.reject(50L, hrUser, " ")).hasMessageContaining("Say why");
        service.reject(50L, hrUser, "Please attach the court affidavit");

        assertThat(r.getStatus()).isEqualTo(ChangeStatus.REJECTED);
        assertThat(profile.getGender()).isEqualTo(Gender.FEMALE);
        verify(notifications).notify(eq(staffUser), contains("not approved: Please attach the court affidavit"), any());
    }

    @Test
    void onlyPendingRequestsCanBeReviewedOrWithdrawn_andOnlyTheOwnerCanWithdraw() {
        ProfileChangeRequest r = pending(ChangeType.GENDER, "{\"gender\":\"OTHER\"}", staffUser);
        User stranger = user(9L, "someone", "Some", "One");
        StaffProfile strangerProfile = StaffProfile.builder().user(stranger).staffNumber("X").build();
        strangerProfile.setId(99L);
        when(staffProfiles.findByUser(stranger)).thenReturn(Optional.of(strangerProfile));

        assertThatThrownBy(() -> service.withdraw(50L, stranger)).isInstanceOf(AccessDeniedException.class);
        service.withdraw(50L, staffUser);
        assertThat(r.getStatus()).isEqualTo(ChangeStatus.WITHDRAWN);
        assertThatThrownBy(() -> service.approve(50L, hrUser, null)).hasMessageContaining("already withdrawn");
    }

    @Test
    void create_doesNotNotifyTheRequesterWhenTheyAreHrThemselves() {
        StaffProfile hrProfile = StaffProfile.builder().user(hrUser).staffNumber("HR-1").build();
        hrProfile.setId(20L);
        when(staffProfiles.findByUser(hrUser)).thenReturn(Optional.of(hrProfile));

        service.create(hrUser, new CreateChangeRequest(ChangeType.TIN, Map.of("tin", "abc-12345"), "New TIN"));

        ArgumentCaptor<ProfileChangeRequest> saved = ArgumentCaptor.forClass(ProfileChangeRequest.class);
        verify(requests).save(saved.capture());
        assertThat(saved.getValue().getRequestedValues()).contains("ABC-12345");
        verify(notifications, never()).notify(eq(hrUser), anyString(), anyString());
    }
}
