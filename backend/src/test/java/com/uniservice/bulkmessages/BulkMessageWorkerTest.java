package com.uniservice.bulkmessages;

import com.uniservice.bulkmessages.entity.*;
import com.uniservice.bulkmessages.repository.BulkMessageDeliveryRepository;
import com.uniservice.bulkmessages.repository.BulkMessageRepository;
import com.uniservice.bulkmessages.service.BulkAudience;
import com.uniservice.bulkmessages.service.BulkMessageWorker;
import com.uniservice.bulkmessages.sms.LogOnlySmsSender;
import com.uniservice.bulkmessages.sms.SmsSendException;
import com.uniservice.bulkmessages.sms.SmsSender;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;

import java.time.*;
import java.util.*;

import static com.uniservice.bulkmessages.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BulkMessageWorkerTest {

    private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

    @Mock private BulkMessageRepository messages;
    @Mock private BulkMessageDeliveryRepository deliveries;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private EmailSender email;
    @Mock private SmsSender sms;
    @Mock private FileStorageService files;

    private BulkMessageWorker worker;
    private StaffProfile ada, bayo, eze;

    @BeforeEach
    void setUp() {
        worker = new BulkMessageWorker(messages, deliveries, new BulkAudience(staffProfiles), email, sms, files,
                Clock.fixed(NOW, ZoneOffset.UTC));
        ada = profile(10L, user(1L, "Ada", "Obi", "ada@uni.edu"), "UI/1", StaffCategory.ACADEMIC, null, 12, "08031234567");
        bayo = profile(11L, user(2L, "Bayo", "Ade", null), "UI/2", StaffCategory.NON_ACADEMIC, null, 7, null);
        eze = profile(14L, user(5L, "Eze", "Nna", "eze@uni.edu"), "UI/5", StaffCategory.ACADEMIC, null, 10, "08030000001");
        eze.getUser().setNotificationsEnabled(false);
        lenient().when(staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED)).thenReturn(List.of(ada, bayo, eze));
        lenient().when(sms.name()).thenReturn("http");
        lenient().when(sms.delivers()).thenReturn(true);
    }

    @Test
    void preparingRecordsSkippedDeliveriesForMissingAddressesAndOptOuts() {
        BulkMessage m = message(BulkMessageStatus.QUEUED, true, true);
        when(messages.findById(5L)).thenReturn(Optional.of(m));

        worker.prepare(5L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BulkMessageDelivery>> rows = ArgumentCaptor.forClass(List.class);
        verify(deliveries).saveAll(rows.capture());
        Map<String, BulkMessageDelivery> byKey = new HashMap<>();
        rows.getValue().forEach(d -> byKey.put(d.getStaff().getStaffNumber() + "/" + d.getChannel(), d));
        assertThat(byKey).hasSize(6);
        assertThat(byKey.get("UI/1/EMAIL").getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(byKey.get("UI/1/SMS").getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(byKey.get("UI/1/SMS").getSegments()).isEqualTo(1);
        assertThat(byKey.get("UI/2/EMAIL").getStatus()).isEqualTo(DeliveryStatus.SKIPPED);
        assertThat(byKey.get("UI/2/EMAIL").getReason()).isEqualTo("No email address");
        assertThat(byKey.get("UI/2/SMS").getReason()).isEqualTo("No phone number on the staff profile");
        assertThat(byKey.get("UI/5/EMAIL").getStatus()).isEqualTo(DeliveryStatus.SKIPPED);
        assertThat(byKey.get("UI/5/EMAIL").getReason()).isEqualTo("Has turned notifications off");
        assertThat(m.getStatus()).isEqualTo(BulkMessageStatus.SENDING);
        assertThat(m.getStartedAt()).isEqualTo(NOW);
        assertThat(m.getSmsProvider()).isEqualTo("http");
    }

    @Test
    void preparingTwiceDoesNotDuplicateDeliveries() {
        BulkMessage m = message(BulkMessageStatus.SENDING, true, false);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        worker.prepare(5L);
        verifyNoInteractions(deliveries);
    }

    @Test
    void aBatchRecordsSentAndFailedWithTheReasonAndFillsPlaceholders() {
        BulkMessage m = message(BulkMessageStatus.SENDING, true, true);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        BulkMessageDelivery mail = pending(m, ada, DeliveryChannel.EMAIL, "ada@uni.edu");
        BulkMessageDelivery text = pending(m, ada, DeliveryChannel.SMS, "08031234567");
        when(deliveries.findByMessageAndStatusOrderByIdAsc(eq(m), eq(DeliveryStatus.PENDING), any())).thenReturn(List.of(mail, text));
        doThrow(new SmsSendException("The SMS provider answered 402: insufficient credit")).when(sms).send(any(), any());

        assertThat(worker.sendBatch(5L, 25)).isEqualTo(2);

        verify(email).deliver("ada@uni.edu", "Note for Ada", "Dear Ada Obi (UI/1)", null);
        verify(sms).send("08031234567", "Hi Ada");
        assertThat(mail.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(mail.getSentAt()).isEqualTo(NOW);
        assertThat(mail.getAttempts()).isEqualTo(1);
        assertThat(text.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(text.getReason()).isEqualTo("The SMS provider answered 402: insufficient credit");
        assertThat(text.getAttempts()).isEqualTo(1);
    }

    @Test
    void anEmailFailureIsRecordedAndARetryUsesTheLatestAddress() {
        BulkMessage m = message(BulkMessageStatus.SENDING, true, false);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        BulkMessageDelivery mail = pending(m, ada, DeliveryChannel.EMAIL, "old@uni.edu");
        mail.setAttempts(1);
        when(deliveries.findByMessageAndStatusOrderByIdAsc(eq(m), eq(DeliveryStatus.PENDING), any())).thenReturn(List.of(mail));
        doThrow(new IllegalStateException("The mail server did not accept it: 550 mailbox unavailable"))
                .when(email).deliver(any(), any(), any(), any());

        worker.sendBatch(5L, 25);

        verify(email).deliver(eq("ada@uni.edu"), any(), any(), any());
        assertThat(mail.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(mail.getReason()).contains("550 mailbox unavailable");
        assertThat(mail.getAttempts()).isEqualTo(2);
    }

    @Test
    void theAttachmentGoesWithEachEmail() {
        BulkMessage m = message(BulkMessageStatus.SENDING, true, false);
        StoredDocument doc = StoredDocument.builder().storageKey("k1").originalFilename("circular.pdf")
                .contentType("application/pdf").sizeBytes(3).build();
        m.setAttachment(doc);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        when(files.loadAsResource(doc)).thenReturn(new ByteArrayResource(new byte[]{1, 2, 3}));
        when(deliveries.findByMessageAndStatusOrderByIdAsc(eq(m), eq(DeliveryStatus.PENDING), any()))
                .thenReturn(List.of(pending(m, ada, DeliveryChannel.EMAIL, "ada@uni.edu")));

        worker.sendBatch(5L, 25);

        ArgumentCaptor<EmailSender.EmailAttachment> att = ArgumentCaptor.forClass(EmailSender.EmailAttachment.class);
        verify(email).deliver(any(), any(), any(), att.capture());
        assertThat(att.getValue().filename()).isEqualTo("circular.pdf");
        assertThat(att.getValue().content()).containsExactly(1, 2, 3);
    }

    @Test
    void logOnlySmsIsMarkedSentWithANote() {
        worker = new BulkMessageWorker(messages, deliveries, new BulkAudience(staffProfiles), email, new LogOnlySmsSender(),
                files, Clock.fixed(NOW, ZoneOffset.UTC));
        BulkMessage m = message(BulkMessageStatus.SENDING, false, true);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        BulkMessageDelivery text = pending(m, ada, DeliveryChannel.SMS, "08031234567");
        when(deliveries.findByMessageAndStatusOrderByIdAsc(eq(m), eq(DeliveryStatus.PENDING), any())).thenReturn(List.of(text));

        worker.sendBatch(5L, 25);

        assertThat(text.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(text.getReason()).startsWith("Log only");
    }

    @Test
    void theMessageIsFinishedOnlyWhenNothingIsPending() {
        BulkMessage m = message(BulkMessageStatus.SENDING, true, false);
        when(messages.findById(5L)).thenReturn(Optional.of(m));
        when(deliveries.countByMessageAndStatus(m, DeliveryStatus.PENDING)).thenReturn(2L, 0L);
        assertThat(worker.finishIfDone(5L)).isFalse();
        assertThat(worker.finishIfDone(5L)).isTrue();
        assertThat(m.getStatus()).isEqualTo(BulkMessageStatus.SENT);
        assertThat(m.getFinishedAt()).isEqualTo(NOW);
    }

    @Test
    void aScheduledMessageIsPickedUpOnlyOnceItsTimeHasCome() {
        BulkMessage due = message(BulkMessageStatus.SCHEDULED, true, false);
        due.setScheduledFor(NOW.minusSeconds(30));
        BulkMessage later = message(BulkMessageStatus.SCHEDULED, true, false);
        later.setId(6L);
        later.setScheduledFor(NOW.plusSeconds(3600));
        BulkMessage queued = message(BulkMessageStatus.QUEUED, true, false);
        queued.setId(7L);
        when(messages.findByStatusInOrderByIdAsc(anyCollection())).thenReturn(List.of(due, later, queued));

        assertThat(worker.dueMessageIds()).containsExactly(5L, 7L);
    }

    @Test
    void aDueScheduledMessageWorksOutItsRecipientsWhenItStarts() {
        BulkMessage m = message(BulkMessageStatus.SCHEDULED, true, false);
        m.setScheduledFor(NOW.minusSeconds(30));
        m.setChosenStaff(new HashSet<>(List.of(ada)));
        when(messages.findById(5L)).thenReturn(Optional.of(m));

        worker.prepare(5L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BulkMessageDelivery>> rows = ArgumentCaptor.forClass(List.class);
        verify(deliveries).saveAll(rows.capture());
        assertThat(rows.getValue()).hasSize(1);
        assertThat(rows.getValue().get(0).getAddress()).isEqualTo("ada@uni.edu");
        assertThat(m.getStatus()).isEqualTo(BulkMessageStatus.SENDING);
    }

    private static BulkMessage message(BulkMessageStatus status, boolean email, boolean sms) {
        BulkMessage m = BulkMessage.builder().subject("Note for {firstName}").body("Dear {fullName} ({staffNumber})")
                .smsText(sms ? "Hi {firstName}" : null).sendEmail(email).sendSms(sms).audienceLabel("All serving staff")
                .status(status).build();
        m.setId(5L);
        return m;
    }

    private static BulkMessageDelivery pending(BulkMessage m, StaffProfile s, DeliveryChannel c, String address) {
        return BulkMessageDelivery.builder().message(m).staff(s).channel(c).address(address).status(DeliveryStatus.PENDING).build();
    }
}
