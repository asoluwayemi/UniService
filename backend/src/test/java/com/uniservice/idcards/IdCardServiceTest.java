package com.uniservice.idcards;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.branding.dto.BrandingDtos.Branding;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.idcards.dto.IdCardDtos.*;
import com.uniservice.idcards.entity.*;
import com.uniservice.idcards.repository.IdCardRepository;
import com.uniservice.idcards.repository.IdCardRequestRepository;
import com.uniservice.idcards.repository.StaffPhotoRepository;
import com.uniservice.idcards.service.IdCardService;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.time.*;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdCardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private IdCardRepository cards;
    @Mock private IdCardRequestRepository requests;
    @Mock private StaffPhotoRepository photos;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private BrandingService branding;
    @Mock private NotificationService notifications;

    private IdCardService service;
    private User adaUser;
    private User hr;
    private StaffProfile ada;
    private StaffPhoto adaPhoto;

    @BeforeEach
    void setUp() {
        MailProperties mail = new MailProperties();
        mail.setAppUrl("https://theuniservice.com/");
        service = new IdCardService(cards, requests, photos, staffProfiles, users, branding, notifications, mail,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        lenient().when(branding.branding()).thenReturn(new Branding("University of Ibadan", "UI", null, "#0f766e",
                null, null, null, null));
        adaUser = User.builder().username("ada@uni.edu").firstName("Ada").lastName("Obi").build();
        adaUser.setId(5L);
        hr = User.builder().username("hr@uni.edu").firstName("Hauwa").lastName("Bello").build();
        hr.setId(9L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").designation("Senior Lecturer")
                .category(StaffCategory.ACADEMIC).employmentStatus(EmploymentStatus.ACTIVE).build();
        ada.setId(10L);
        adaPhoto = StaffPhoto.builder().staffProfile(ada).photo(new byte[]{1, 2, 3}).contentType("image/jpeg").build();
        lenient().when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(cards.save(any())).thenAnswer(inv -> {
            IdCard c = inv.getArgument(0);
            if (c.getId() == null) c.setId(70L);
            return c;
        });
        lenient().when(requests.save(any())).thenAnswer(inv -> {
            IdCardRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(30L);
            return r;
        });
        lenient().when(cards.nextSerial()).thenReturn(7L);
    }

    @Test
    void issuingReplacesTheActiveCardAndUsesThePhotoFromTheRequest() {
        IdCard old = card("UI/ID/2024/00001", IdCardStatus.ACTIVE, TODAY.plusYears(2));
        IdCardRequest request = IdCardRequest.builder().staffProfile(ada).reason(IdCardRequestReason.DAMAGED)
                .photo(new byte[]{9, 9}).photoContentType("image/jpeg").build();
        request.setId(30L);
        when(requests.findById(30L)).thenReturn(Optional.of(request));
        when(photos.findByStaffProfile(ada)).thenReturn(Optional.of(adaPhoto));
        when(cards.findByStaffProfileAndStatus(ada, IdCardStatus.ACTIVE)).thenReturn(List.of(old));

        CardResponse issued = service.issue(new IssueRequest(10L, 30L, TODAY.plusYears(5)), hr);

        assertThat(issued.cardNumber()).isEqualTo("UI/ID/2026/00007");
        assertThat(issued.verificationCode()).hasSize(12);
        assertThat(issued.displayStatus()).isEqualTo("ACTIVE");
        assertThat(adaPhoto.getPhoto()).containsExactly(9, 9);
        assertThat(old.getStatus()).isEqualTo(IdCardStatus.REPLACED);
        assertThat(old.getEndReason()).isEqualTo("Replaced by card UI/ID/2026/00007");
        assertThat(request.getStatus()).isEqualTo(IdCardRequestStatus.ISSUED);
        verify(notifications).notify(eq(adaUser), contains("UI/ID/2026/00007 is ready"), eq("/my-id-card"));
    }

    @Test
    void cannotIssueWithoutAPhotoOrWithABadExpiry() {
        when(photos.findByStaffProfile(ada)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.issue(new IssueRequest(10L, null, TODAY.plusYears(5)), hr))
                .hasMessageContaining("passport photo");
        assertThatThrownBy(() -> service.issue(new IssueRequest(10L, null, TODAY), hr))
                .hasMessageContaining("future");
        assertThatThrownBy(() -> service.issue(new IssueRequest(10L, null, TODAY.plusYears(11)), hr))
                .hasMessageContaining("at most 10 years");
    }

    @Test
    void reportingACardLostStopsItAtOnceAndTellsHr() {
        IdCard active = card("UI/ID/2025/00003", IdCardStatus.ACTIVE, TODAY.plusYears(3));
        when(cards.findByStaffProfileAndStatus(ada, IdCardStatus.ACTIVE)).thenReturn(List.of(active));
        when(photos.existsByStaffProfile(ada)).thenReturn(true);
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));

        RequestResponse r = service.request(adaUser, IdCardRequestReason.LOST, "Lost on the bus", null);

        assertThat(r.status()).isEqualTo(IdCardRequestStatus.REQUESTED);
        assertThat(active.getStatus()).isEqualTo(IdCardStatus.LOST);
        assertThat(active.getEndedBy()).isEqualTo("Ada Obi");
        verify(notifications).notify(eq(hr), eq("Ada Obi has asked for a replacement ID card (card reported lost)"), eq("/id-cards"));
    }

    @Test
    void aRequestNeedsAPhotoWhenHrHasNone() throws Exception {
        when(photos.existsByStaffProfile(ada)).thenReturn(false);
        assertThatThrownBy(() -> service.request(adaUser, IdCardRequestReason.FIRST_CARD, null, null))
                .hasMessageContaining("add a passport photo");

        MockMultipartFile photo = new MockMultipartFile("photo", "me.png", "image/png", IdCardPdfAndPhotoTest.png(400, 500));
        RequestResponse r = service.request(adaUser, IdCardRequestReason.FIRST_CARD, null, photo);
        assertThat(r.hasPhoto()).isTrue();
    }

    @Test
    void refusesASecondWaitingRequestOrAFirstCardWhenOneIsActive() {
        when(requests.existsByStaffProfileAndStatus(ada, IdCardRequestStatus.REQUESTED)).thenReturn(true);
        assertThatThrownBy(() -> service.request(adaUser, IdCardRequestReason.DAMAGED, null, null))
                .hasMessageContaining("already have a card request");

        when(requests.existsByStaffProfileAndStatus(ada, IdCardRequestStatus.REQUESTED)).thenReturn(false);
        when(cards.findByStaffProfileAndStatus(ada, IdCardStatus.ACTIVE))
                .thenReturn(List.of(card("UI/ID/2025/00003", IdCardStatus.ACTIVE, TODAY.plusYears(1))));
        assertThatThrownBy(() -> service.request(adaUser, IdCardRequestReason.FIRST_CARD, null, null))
                .hasMessageContaining("already have a card");
    }

    @Test
    void verifyReportsValidExpiredStoppedAndUnknownCards() {
        IdCard valid = card("A", IdCardStatus.ACTIVE, TODAY.plusDays(1));
        IdCard expired = card("B", IdCardStatus.ACTIVE, TODAY.minusDays(1));
        IdCard lost = card("C", IdCardStatus.LOST, TODAY.plusYears(1));
        when(cards.findByVerificationCode("AAAAAAAAAAAA")).thenReturn(Optional.of(valid));
        when(cards.findByVerificationCode("BBBBBBBBBBBB")).thenReturn(Optional.of(expired));
        when(cards.findByVerificationCode("CCCCCCCCCCCC")).thenReturn(Optional.of(lost));

        Verification v = service.verify("aaaa-aaaa-aaaa");
        assertThat(v.status()).isEqualTo("VALID");
        assertThat(v.valid()).isTrue();
        assertThat(v.staffName()).isEqualTo("Ada Obi");
        assertThat(service.verify("BBBBBBBBBBBB").status()).isEqualTo("EXPIRED");
        assertThat(service.verify("CCCCCCCCCCCC").status()).isEqualTo("LOST");
        Verification unknown = service.verify("short");
        assertThat(unknown.status()).isEqualTo("NOT_FOUND");
        assertThat(unknown.staffName()).isNull();

        assertThat(service.verifyPhoto("AAAAAAAAAAAA")).isNotEmpty();
        assertThatThrownBy(() -> service.verifyPhoto("CCCCCCCCCCCC")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void hrCanMarkACardLostOrCancelledButNotReplaced() {
        IdCard active = card("A", IdCardStatus.ACTIVE, TODAY.plusYears(1));
        active.setId(70L);
        when(cards.findById(70L)).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> service.endCard(70L, new EndRequest(IdCardStatus.REPLACED, "x"), hr))
                .hasMessageContaining("lost or cancelled");
        CardResponse ended = service.endCard(70L, new EndRequest(IdCardStatus.CANCELLED, "Left on transfer"), hr);
        assertThat(ended.status()).isEqualTo(IdCardStatus.CANCELLED);
        verify(notifications).notify(eq(adaUser), contains("has been cancelled"), eq("/my-id-card"));
        assertThatThrownBy(() -> service.endCard(70L, new EndRequest(IdCardStatus.LOST, "x"), hr))
                .hasMessageContaining("already been stopped");
    }

    @Test
    void suggestedExpiryStopsAtTheEndOfAFixedTermContract() {
        ada.setContractEndDate(TODAY.plusYears(2));
        when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada));
        when(photos.staffIdsWithPhoto()).thenReturn(List.of(10L));
        when(cards.findByStatus(IdCardStatus.ACTIVE)).thenReturn(List.of());

        StaffOption option = service.staffOptions().get(0);

        assertThat(option.suggestedExpiry()).isEqualTo(TODAY.plusYears(2));
        assertThat(option.hasPhoto()).isTrue();
    }

    private IdCard card(String number, IdCardStatus status, LocalDate expires) {
        return IdCard.builder().cardNumber(number).verificationCode("CODE").staffProfile(ada).staffName("Ada Obi")
                .staffNumber("UI/1234").photo(new byte[]{1}).issuedOn(TODAY.minusYears(1)).expiresOn(expires)
                .status(status).issuedBy("HR").build();
    }
}
