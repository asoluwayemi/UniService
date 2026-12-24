package com.uniservice.bulkmessages.service;

import com.uniservice.bulkmessages.entity.*;
import com.uniservice.bulkmessages.repository.BulkMessageDeliveryRepository;
import com.uniservice.bulkmessages.repository.BulkMessageRepository;
import com.uniservice.bulkmessages.sms.SmsSegments;
import com.uniservice.bulkmessages.sms.SmsSender;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.notification.email.EmailSender.EmailAttachment;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Does the sending for {@link BulkMessageDispatcher}, one short transaction per step: work out the recipients when a
 * message starts, then send its pending deliveries a batch at a time, recording each outcome.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BulkMessageWorker {

    static final String OPTED_OUT = "Has turned notifications off";
    static final String NO_EMAIL = "No email address";
    static final String NO_PHONE = "No phone number on the staff profile";
    static final String LOG_ONLY = "Log only: SMS is not switched on, so it was written to the server log instead";

    private final BulkMessageRepository messages;
    private final BulkMessageDeliveryRepository deliveries;
    private final BulkAudience audience;
    private final EmailSender email;
    private final SmsSender sms;
    private final FileStorageService files;
    private final Clock clock;

    /** Messages with something to do now: queued, part-sent, or scheduled for a time that has come. */
    @Transactional(readOnly = true)
    public List<Long> dueMessageIds() {
        Instant now = clock.instant();
        return messages.findByStatusInOrderByIdAsc(
                        List.of(BulkMessageStatus.SCHEDULED, BulkMessageStatus.QUEUED, BulkMessageStatus.SENDING)).stream()
                .filter(m -> m.getStatus() != BulkMessageStatus.SCHEDULED
                        || m.getScheduledFor() == null || !m.getScheduledFor().isAfter(now))
                .map(BulkMessage::getId)
                .toList();
    }

    /** The first time a message is picked up: one delivery per recipient and channel, then it is SENDING. */
    @Transactional
    public void prepare(Long id) {
        BulkMessage m = find(id);
        if (m.getStatus() != BulkMessageStatus.QUEUED && m.getStatus() != BulkMessageStatus.SCHEDULED) return;
        List<Long> chosen = m.getChosenStaff().stream().map(StaffProfile::getId).toList();
        List<StaffProfile> recipients = audience.resolve(m.getAudienceCategory(), m.getUnits(), m.getGradeMin(),
                m.getGradeMax(), chosen);
        List<BulkMessageDelivery> rows = new ArrayList<>();
        for (StaffProfile s : recipients) {
            if (m.isSendEmail()) rows.add(delivery(m, s, DeliveryChannel.EMAIL));
            if (m.isSendSms()) rows.add(delivery(m, s, DeliveryChannel.SMS));
        }
        deliveries.saveAll(rows);
        m.setStatus(BulkMessageStatus.SENDING);
        m.setStartedAt(clock.instant());
        if (m.isSendSms()) m.setSmsProvider(sms.name());
        messages.save(m);
        log.info("Bulk message {} started: {} recipient(s), {} delivery row(s)", id, recipients.size(), rows.size());
    }

    private BulkMessageDelivery delivery(BulkMessage m, StaffProfile s, DeliveryChannel channel) {
        String address = channel == DeliveryChannel.EMAIL ? BulkAudience.email(s) : BulkAudience.phone(s);
        BulkMessageDelivery d = BulkMessageDelivery.builder().message(m).staff(s).channel(channel).address(address)
                .status(DeliveryStatus.PENDING).build();
        if (channel == DeliveryChannel.SMS) d.setSegments(SmsSegments.of(Placeholders.fill(m.getSmsText(), s)).segments());
        if (BulkAudience.optedOut(s)) skip(d, OPTED_OUT);
        else if (address == null) skip(d, channel == DeliveryChannel.EMAIL ? NO_EMAIL : NO_PHONE);
        return d;
    }

    private static void skip(BulkMessageDelivery d, String reason) {
        d.setStatus(DeliveryStatus.SKIPPED);
        d.setReason(reason);
    }

    /** Sends up to {@code size} pending deliveries; returns how many it tried (0 when none are left). */
    @Transactional
    public int sendBatch(Long id, int size) {
        BulkMessage m = find(id);
        if (m.getStatus() != BulkMessageStatus.SENDING) return 0;
        List<BulkMessageDelivery> batch = deliveries.findByMessageAndStatusOrderByIdAsc(m, DeliveryStatus.PENDING,
                PageRequest.of(0, Math.max(1, size)));
        if (batch.isEmpty()) return 0;
        Attachment attachment = null;
        for (BulkMessageDelivery d : batch) {
            if (d.getChannel() == DeliveryChannel.EMAIL && m.getAttachment() != null && attachment == null) {
                attachment = loadAttachment(m.getAttachment());
            }
            attempt(m, d, attachment);
        }
        deliveries.saveAll(batch);
        return batch.size();
    }

    private void attempt(BulkMessage m, BulkMessageDelivery d, Attachment attachment) {
        StaffProfile s = d.getStaff();
        d.setAttempts(d.getAttempts() + 1);
        d.setLastAttemptAt(clock.instant());
        // Use the latest address, in case it was added or corrected since the last try.
        String current = d.getChannel() == DeliveryChannel.EMAIL ? BulkAudience.email(s) : BulkAudience.phone(s);
        if (current != null) d.setAddress(current);
        try {
            if (d.getAddress() == null) {
                throw new IllegalStateException(d.getChannel() == DeliveryChannel.EMAIL ? NO_EMAIL : NO_PHONE);
            }
            if (d.getChannel() == DeliveryChannel.EMAIL) {
                if (attachment != null && attachment.error != null) throw new IllegalStateException(attachment.error);
                email.deliver(d.getAddress(), Placeholders.fill(m.getSubject(), s), Placeholders.fill(m.getBody(), s),
                        attachment == null ? null : attachment.file);
                d.setReason(null);
            } else {
                String text = Placeholders.fill(m.getSmsText(), s);
                d.setSegments(SmsSegments.of(text).segments());
                sms.send(d.getAddress(), text);
                d.setReason(sms.delivers() ? null : LOG_ONLY);
            }
            d.setStatus(DeliveryStatus.SENT);
            d.setSentAt(clock.instant());
        } catch (RuntimeException e) {
            d.setStatus(DeliveryStatus.FAILED);
            d.setReason(reason(e));
        }
    }

    /** Marks the message SENT once nothing is pending; returns whether it did. */
    @Transactional
    public boolean finishIfDone(Long id) {
        BulkMessage m = find(id);
        if (m.getStatus() != BulkMessageStatus.SENDING) return false;
        if (deliveries.countByMessageAndStatus(m, DeliveryStatus.PENDING) > 0) return false;
        m.setStatus(BulkMessageStatus.SENT);
        m.setFinishedAt(clock.instant());
        messages.save(m);
        log.info("Bulk message {} finished", id);
        return true;
    }

    private record Attachment(EmailAttachment file, String error) {}

    private Attachment loadAttachment(StoredDocument doc) {
        try (InputStream in = files.loadAsResource(doc).getInputStream()) {
            return new Attachment(new EmailAttachment(doc.getOriginalFilename(), doc.getContentType(), in.readAllBytes()), null);
        } catch (Exception e) {
            log.warn("Could not read the attachment of a bulk message: {}", e.getMessage());
            return new Attachment(null, "The attachment could not be read");
        }
    }

    static String reason(RuntimeException e) {
        String r = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        r = r.replaceAll("\\s+", " ").trim();
        return r.length() > 500 ? r.substring(0, 497) + "..." : r;
    }

    private BulkMessage find(Long id) {
        return messages.findById(id).orElseThrow(() -> new NoSuchElementException("Message not found"));
    }
}
