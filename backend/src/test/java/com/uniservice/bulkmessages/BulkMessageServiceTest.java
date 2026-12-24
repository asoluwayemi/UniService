package com.uniservice.bulkmessages;

import com.uniservice.auth.entity.User;
import com.uniservice.bulkmessages.dto.BulkMessageDtos.*;
import com.uniservice.bulkmessages.entity.*;
import com.uniservice.bulkmessages.repository.BulkMessageDeliveryRepository;
import com.uniservice.bulkmessages.repository.BulkMessageRepository;
import com.uniservice.bulkmessages.service.BulkAudience;
import com.uniservice.bulkmessages.service.BulkMessageDispatcher;
import com.uniservice.bulkmessages.service.BulkMessageService;
import com.uniservice.bulkmessages.sms.LogOnlySmsSender;
import com.uniservice.bulkmessages.sms.SmsProperties;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.*;

import static com.uniservice.bulkmessages.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BulkMessageServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

    @Mock private BulkMessageRepository messages;
    @Mock private BulkMessageDeliveryRepository deliveries;
    @Mock private OrgUnitRepository orgUnits;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private FileStorageService files;
    @Mock private BulkMessageDispatcher dispatcher;

    private final MailProperties mail = new MailProperties();
    private final SmsProperties smsProps = new SmsProperties();
    private BulkMessageService service;

    private OrgUnit science, physics, bursary;
    private StaffProfile ada, bayo, chi, dayo, eze;
    private final User hr = user(90L, "Hauwa", "Bello", "hr@uni.edu");

    @BeforeEach
    void setUp() {
        mail.setEnabled(true);
        mail.setHost("smtp.uni.edu");
        service = new BulkMessageService(messages, deliveries, orgUnits, staffProfiles, new BulkAudience(staffProfiles),
                files, mail, smsProps, new LogOnlySmsSender(), dispatcher, Clock.fixed(NOW, ZoneOffset.UTC));
        science = unit(1L, "Faculty of Science", null);
        physics = unit(2L, "Department of Physics", science);
        bursary = unit(3L, "Bursary", null);
        ada = profile(10L, user(1L, "Ada", "Obi", "ada@uni.edu"), "UI/1", StaffCategory.ACADEMIC, physics, 12, "08031234567");
        bayo = profile(11L, user(2L, "Bayo", "Ade", null), "UI/2", StaffCategory.NON_ACADEMIC, bursary, 7, "0803 999 0000");
        chi = profile(12L, user(3L, "Chi", "Eke", "chi@uni.edu"), "UI/3", StaffCategory.ACADEMIC, science, 15, null);
        dayo = profile(13L, user(4L, "Dayo", "Ola", "dayo@uni.edu"), "UI/4", StaffCategory.NON_ACADEMIC, physics, 9, "123");
        eze = profile(14L, user(5L, "Eze", "Nna", "eze@uni.edu"), "UI/5", StaffCategory.ACADEMIC, bursary, 10, "08030000001");
        eze.getUser().setNotificationsEnabled(false);
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED))
                .thenReturn(List.of(ada, bayo, chi, dayo, eze));
        lenient().when(orgUnits.findAllById(List.of(1L))).thenReturn(List.of(science));
        lenient().when(messages.save(any())).thenAnswer(inv -> {
            BulkMessage m = inv.getArgument(0);
            if (m.getId() == null) m.setId(77L);
            return m;
        });
    }

    @Test
    void noFiltersReachesAllServingStaff() {
        Preview p = service.preview(compose(true, false, audience(null, null, null, null, null)));
        assertThat(p.recipients()).isEqualTo(5);
        assertThat(p.audienceLabel()).isEqualTo("All serving staff");
    }

    @Test
    void aUnitIncludesItsSubUnitsAndFiltersCombine() {
        Preview p = service.preview(compose(true, false, audience(null, List.of(1L), null, null, null)));
        assertThat(p.recipients()).isEqualTo(3); // Physics (Ada, Dayo) and Science itself (Chi)
        Preview academic = service.preview(compose(true, false, audience(StaffCategory.ACADEMIC, List.of(1L), null, null, null)));
        assertThat(academic.recipients()).isEqualTo(2);
        assertThat(academic.audienceLabel()).isEqualTo("Academic staff in Faculty of Science");
        Preview graded = service.preview(compose(true, false, audience(StaffCategory.ACADEMIC, List.of(1L), 13, 16, null)));
        assertThat(graded.recipients()).isEqualTo(1);
        assertThat(graded.sample().staffName()).isEqualTo("Chi Eke");
        assertThat(graded.audienceLabel()).endsWith("grade levels 13 to 16");
    }

    @Test
    void aGradeRangeLeavesOutStaffWithNoGrade() {
        ada.setGradeLevel(null);
        Preview p = service.preview(compose(true, false, audience(null, null, 10, 12, null)));
        assertThat(p.recipients()).isEqualTo(1); // Eze (10); Ada has no grade now, the others are outside
    }

    @Test
    void handPickedStaffAreTheWholeAudienceAndMustStillBeServing() {
        Preview p = service.preview(compose(true, false, audience(StaffCategory.ACADEMIC, List.of(1L), null, null, List.of(11L, 13L))));
        assertThat(p.recipients()).isEqualTo(2);
        assertThat(p.audienceLabel()).isEqualTo("2 chosen staff members");
        assertThatThrownBy(() -> service.preview(compose(true, false, audience(null, null, null, null, List.of(11L, 999L)))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no longer serving");
    }

    @Test
    void previewCountsMissingAddressesAndOptOutsAndShowsOnePersonsCopy() {
        ComposeRequest req = new ComposeRequest("Hello {firstName}", "Dear {fullName} of {unit}", "Hi {firstName}, see email",
                true, true, audience(null, null, null, null, null), null, null, 10L);
        Preview p = service.preview(req);
        assertThat(p.recipients()).isEqualTo(5);
        assertThat(p.optedOut()).isEqualTo(1);           // Eze
        assertThat(p.withEmail()).isEqualTo(3);          // Ada, Chi, Dayo
        assertThat(p.missingEmail()).isEqualTo(1);       // Bayo
        assertThat(p.withPhone()).isEqualTo(2);          // Ada, Bayo
        assertThat(p.missingPhone()).isEqualTo(2);       // Chi (none), Dayo (too short)
        assertThat(p.sample().subject()).isEqualTo("Hello Ada");
        assertThat(p.sample().body()).isEqualTo("Dear Ada Obi of Department of Physics");
        assertThat(p.sample().smsText()).isEqualTo("Hi Ada, see email");
        assertThat(p.sms().segments()).isEqualTo(1);
        assertThat(p.sms().maxSegments()).isEqualTo(3);
    }

    @Test
    void emailIsRefusedWhenItIsNotSetUp() {
        mail.setEnabled(false);
        assertThatThrownBy(() -> service.preview(compose(true, false, audience(null, null, null, null, null))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Email is not set up");
        assertThat(service.settings().emailConfigured()).isFalse();
        assertThat(service.preview(compose(false, true, audience(null, null, null, null, null))).recipients()).isEqualTo(5);
    }

    @Test
    void unknownPlaceholdersAndMissingChannelsAreRefused() {
        assertThatThrownBy(() -> service.preview(new ComposeRequest("Hi {name}", "Body", null, true, false,
                audience(null, null, null, null, null), null, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("{name}");
        assertThatThrownBy(() -> service.preview(compose(false, false, audience(null, null, null, null, null))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Choose email, SMS or both");
    }

    @Test
    void anSmsLongerThanTheLimitIsRefused() {
        ComposeRequest req = new ComposeRequest("S", "B", "x".repeat(470), false, true,
                audience(null, null, null, null, null), null, null, null);
        assertThatThrownBy(() -> service.send(req, hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("too long");
        verify(messages, never()).save(any());
    }

    @Test
    void sendingNowQueuesTheMessageAndWakesTheSenderWithoutWaitingForIt() {
        MessageSummary s = service.send(compose(true, true, audience(null, List.of(1L), null, null, null)), hr);
        assertThat(s.status()).isEqualTo(BulkMessageStatus.QUEUED);
        ArgumentCaptor<BulkMessage> saved = ArgumentCaptor.forClass(BulkMessage.class);
        verify(messages).save(saved.capture());
        assertThat(saved.getValue().getUnits()).containsExactly(science);
        assertThat(saved.getValue().getRequestedBy()).isEqualTo("Hauwa Bello");
        verify(dispatcher).kick();
        verifyNoInteractions(deliveries); // recipients are worked out by the background sender
    }

    @Test
    void sendingForLaterHoldsTheMessageUntilThen() {
        Instant later = NOW.plus(Duration.ofHours(3));
        MessageSummary s = service.send(new ComposeRequest("S", "B", null, true, false,
                audience(null, null, null, null, null), null, later, null), hr);
        assertThat(s.status()).isEqualTo(BulkMessageStatus.SCHEDULED);
        assertThat(s.scheduledFor()).isEqualTo(later);
        verify(dispatcher, never()).kick();
        assertThatThrownBy(() -> service.send(new ComposeRequest("S", "B", null, true, false,
                audience(null, null, null, null, null), null, NOW.plus(Duration.ofDays(400)), null), hr))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("a year");
    }

    @Test
    void aScheduledMessageCanBeCancelledButNotOneThatHasStarted() {
        BulkMessage m = message(BulkMessageStatus.SCHEDULED);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        assertThat(service.cancel(5L, hr).status()).isEqualTo(BulkMessageStatus.CANCELLED);
        m.setStatus(BulkMessageStatus.SENDING);
        assertThatThrownBy(() -> service.cancel(5L, hr)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void retryPutsFailedDeliveriesBackInTheQueue() {
        BulkMessage m = message(BulkMessageStatus.SENT);
        m.setFinishedAt(NOW);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        BulkMessageDelivery failed = BulkMessageDelivery.builder().message(m).staff(ada).channel(DeliveryChannel.EMAIL)
                .address("ada@uni.edu").status(DeliveryStatus.FAILED).reason("Mailbox full").attempts(1).build();
        when(deliveries.findByMessageAndStatus(m, DeliveryStatus.FAILED)).thenReturn(List.of(failed));
        when(deliveries.countsFor(List.of(5L))).thenReturn(List.of());

        MessageSummary s = service.retryFailed(5L);

        assertThat(failed.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(failed.getReason()).isNull();
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(s.status()).isEqualTo(BulkMessageStatus.SENDING);
        assertThat(m.getFinishedAt()).isNull();
        verify(dispatcher).kick();
    }

    @Test
    void retryWithNothingFailedIsRefused() {
        BulkMessage m = message(BulkMessageStatus.SENT);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        when(deliveries.findByMessageAndStatus(m, DeliveryStatus.FAILED)).thenReturn(List.of());
        assertThatThrownBy(() -> service.retryFailed(5L)).isInstanceOf(IllegalArgumentException.class);
        verify(dispatcher, never()).kick();
    }

    @Test
    void historyCountsDeliveriesPerChannel() {
        BulkMessage m = message(BulkMessageStatus.SENT);
        m.setSendSms(true);
        when(messages.findTop200ByOrderByCreatedAtDesc()).thenReturn(List.of(m));
        when(deliveries.countsFor(List.of(5L))).thenReturn(List.of(
                new Object[]{5L, DeliveryChannel.EMAIL, DeliveryStatus.SENT, 3L},
                new Object[]{5L, DeliveryChannel.EMAIL, DeliveryStatus.SKIPPED, 1L},
                new Object[]{5L, DeliveryChannel.SMS, DeliveryStatus.FAILED, 2L}));
        MessageSummary s = service.list().get(0);
        assertThat(s.email()).isEqualTo(new Counts(4, 0, 3, 0, 1));
        assertThat(s.sms()).isEqualTo(new Counts(2, 0, 0, 2, 0));
    }

    private BulkMessage message(BulkMessageStatus status) {
        BulkMessage m = BulkMessage.builder().subject("S").body("B").sendEmail(true).audienceLabel("All serving staff")
                .status(status).build();
        m.setId(5L);
        return m;
    }

    private static ComposeRequest compose(boolean email, boolean sms, AudienceRequest audience) {
        return new ComposeRequest("Subject", "Dear {firstName}", sms ? "Hi {firstName}" : null, email, sms, audience,
                null, null, null);
    }

    private static AudienceRequest audience(StaffCategory c, List<Long> units, Integer min, Integer max, List<Long> staff) {
        return new AudienceRequest(c, units, min, max, staff);
    }
}
