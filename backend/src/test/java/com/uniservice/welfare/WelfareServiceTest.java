package com.uniservice.welfare;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.welfare.dto.WelfareDtos.*;
import com.uniservice.welfare.entity.*;
import com.uniservice.welfare.repository.WelfareAmountRepository;
import com.uniservice.welfare.repository.WelfareRequestRepository;
import com.uniservice.welfare.service.WelfareService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WelfareServiceTest {

    @Mock private WelfareRequestRepository requests;
    @Mock private WelfareAmountRepository amounts;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;
    @Mock private FileStorageService storage;

    private final Clock clock = Clock.fixed(Instant.parse("2027-03-10T09:00:00Z"), ZoneOffset.UTC);
    private WelfareService service;
    private User adaUser, hr;
    private StaffProfile ada;

    @BeforeEach
    void setUp() {
        service = new WelfareService(requests, amounts, staffProfiles, users, notifications, storage, clock);
        adaUser = User.builder().firstName("Ada").lastName("Obi").username("ada").build();
        adaUser.setId(1L);
        hr = User.builder().firstName("Hauwa").lastName("Bello").username("hr").build();
        hr.setId(2L);
        ada = StaffProfile.builder().staffNumber("UI/1").user(adaUser).build();
        ada.setId(10L);
        when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        when(staffProfiles.findById(10L)).thenReturn(Optional.of(ada));
        when(requests.save(any())).thenAnswer(inv -> {
            WelfareRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(50L);
            return r;
        });
        when(users.findByRoles_NameAndEnabledTrue("HR_ADMIN")).thenReturn(List.of(hr));
        when(amounts.findByWelfareType(WelfareType.BEREAVEMENT)).thenReturn(Optional.of(
                WelfareAmount.builder().welfareType(WelfareType.BEREAVEMENT).amount(new BigDecimal("50000.00")).build()));
    }

    private WelfareRequest submitted(WelfareType type) {
        WelfareRequest r = WelfareRequest.builder().staffProfile(ada).welfareType(type).note("x").raisedBy("ada").build();
        r.setId(50L);
        when(requests.findById(50L)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void staffRaiseARequestWithADocumentAndTheOfficerIsTold() {
        MockMultipartFile file = new MockMultipartFile("file", "death-certificate.pdf", "application/pdf", new byte[]{1});
        StoredDocument doc = new StoredDocument();
        doc.setOriginalFilename("death-certificate.pdf");
        when(storage.store(file, adaUser)).thenReturn(doc);

        WelfareResponse r = service.submit(new RequestInput(WelfareType.BEREAVEMENT, "  My father passed away  ", null), file, adaUser);

        assertThat(r.status()).isEqualTo(WelfareStatus.SUBMITTED);
        assertThat(r.note()).isEqualTo("My father passed away");
        assertThat(r.hasDocument()).isTrue();
        assertThat(r.standardAmount()).isEqualByComparingTo("50000");
        assertThat(r.raisedByHr()).isFalse();
        verify(notifications).notify(eq(hr), contains("bereavement of a close relative"), eq("/welfare"));
    }

    @Test
    void hrCanRaiseARequestForAStaffMemberWhoIsNotified() {
        WelfareResponse r = service.raiseFor(new RequestInput(WelfareType.SERIOUS_ILLNESS, "In hospital", 10L), null, hr);

        assertThat(r.raisedByHr()).isTrue();
        assertThat(r.raisedBy()).isEqualTo("hr");
        assertThat(r.hasDocument()).isFalse();
        verify(notifications).notify(eq(adaUser), contains("HR has raised a welfare request for you"), eq("/my-welfare"));
        assertThatThrownBy(() -> service.raiseFor(new RequestInput(WelfareType.WEDDING, "x", null), null, hr))
                .hasMessageContaining("Choose the staff member");
    }

    @Test
    void approvalPaysTheStandardAmountUnlessTheOfficerGivesAReason() {
        WelfareRequest r = submitted(WelfareType.BEREAVEMENT);

        assertThatThrownBy(() -> service.approve(50L, new ApproveInput(new BigDecimal("60000"), null), hr))
                .hasMessageContaining("Say why the amount differs from the standard ₦50,000.00");

        WelfareResponse approved = service.approve(50L, new ApproveInput(null, null), hr);

        assertThat(approved.status()).isEqualTo(WelfareStatus.APPROVED);
        assertThat(approved.amount()).isEqualByComparingTo("50000");
        assertThat(r.getDecidedBy()).isEqualTo("hr");
        verify(notifications).notify(eq(adaUser), contains("was approved: ₦50,000.00 will be paid"), eq("/my-welfare"));
        assertThatThrownBy(() -> service.approve(50L, new ApproveInput(null, null), hr)).hasMessageContaining("already been decided");
    }

    @Test
    void typesWithoutAStandardAmountNeedOneOnApproval() {
        submitted(WelfareType.OTHER);
        assertThatThrownBy(() -> service.approve(50L, new ApproveInput(null, null), hr)).hasMessageContaining("Enter the amount");
        assertThat(service.approve(50L, new ApproveInput(new BigDecimal("15000"), "Fire at home"), hr).amount()).isEqualByComparingTo("15000");
    }

    @Test
    void officersCannotDecideTheirOwnRequest() {
        submitted(WelfareType.WEDDING);
        assertThatThrownBy(() -> service.approve(50L, new ApproveInput(new BigDecimal("1"), null), adaUser))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.decline(50L, new DeclineInput("no"), adaUser)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aDeclineIsExplainedToTheStaffMember() {
        submitted(WelfareType.WEDDING);
        WelfareResponse r = service.decline(50L, new DeclineInput("Already paid for this wedding"), hr);
        assertThat(r.status()).isEqualTo(WelfareStatus.DECLINED);
        verify(notifications).notify(eq(adaUser), contains("not approved: Already paid for this wedding"), eq("/my-welfare"));
        assertThatThrownBy(() -> service.recordPayment(50L, new PaymentInput(LocalDate.of(2027, 3, 9), "T"), hr))
                .hasMessageContaining("Only an approved request");
    }

    @Test
    void paymentIsRecordedOnceApprovedAndTheStaffMemberIsTold() {
        WelfareRequest r = submitted(WelfareType.CHILDBIRTH);
        r.setStatus(WelfareStatus.APPROVED);
        r.setAmount(new BigDecimal("20000.00"));

        assertThatThrownBy(() -> service.recordPayment(50L, new PaymentInput(LocalDate.of(2027, 3, 11), "T"), hr))
                .hasMessageContaining("future");
        WelfareResponse paid = service.recordPayment(50L, new PaymentInput(LocalDate.of(2027, 3, 10), " TRF-9 "), hr);

        assertThat(paid.status()).isEqualTo(WelfareStatus.PAID);
        assertThat(paid.paymentReference()).isEqualTo("TRF-9");
        verify(notifications).notify(eq(adaUser), contains("₦20,000.00 has been paid (ref TRF-9)"), eq("/my-welfare"));
    }

    @Test
    void onlyTheOwnerCanCancelAndOnlyWhileWaiting() {
        WelfareRequest r = submitted(WelfareType.WEDDING);
        assertThatThrownBy(() -> service.cancel(50L, hr)).isInstanceOf(AccessDeniedException.class);
        assertThat(service.cancel(50L, adaUser).status()).isEqualTo(WelfareStatus.CANCELLED);
        assertThat(r.getStatus()).isEqualTo(WelfareStatus.CANCELLED);
        assertThatThrownBy(() -> service.cancel(50L, adaUser)).hasMessageContaining("still waiting");
    }

    @Test
    void hrSetsAmountsPerTypeAndZeroClearsOne() {
        WelfareAmount existing = WelfareAmount.builder().welfareType(WelfareType.WEDDING).amount(new BigDecimal("10000")).build();
        when(amounts.findByWelfareType(WelfareType.WEDDING)).thenReturn(Optional.of(existing));

        service.setAmounts(new AmountsInput(List.of(
                new AmountInput(WelfareType.CHILDBIRTH, new BigDecimal("25000")),
                new AmountInput(WelfareType.WEDDING, BigDecimal.ZERO),
                new AmountInput(WelfareType.OTHER, new BigDecimal("999")))), hr);

        verify(amounts).save(argThat(a -> a.getWelfareType() == WelfareType.CHILDBIRTH && a.getAmount().compareTo(new BigDecimal("25000")) == 0));
        verify(amounts).delete(existing);
        verify(amounts, never()).save(argThat(a -> a.getWelfareType() == WelfareType.OTHER));
        assertThat(service.listAmounts()).extracting(AmountResponse::type).containsExactly(WelfareType.values());
    }

    @Test
    void theWelfareOfficerSeesQueuesInWaitingForYou() {
        when(requests.countByStatus(WelfareStatus.SUBMITTED)).thenReturn(2L);
        when(requests.countByStatus(WelfareStatus.APPROVED)).thenReturn(1L);
        assertThat(service.pendingActions(hr, Set.of("WELFARE_MANAGE"))).extracting(PendingAction::title)
                .containsExactly("Welfare requests to decide", "Approved welfare payments to record");
        assertThat(service.pendingActions(hr, Set.of("COOPERATIVE_MANAGE"))).isEmpty();
    }
}
