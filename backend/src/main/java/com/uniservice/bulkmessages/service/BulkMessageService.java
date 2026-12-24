package com.uniservice.bulkmessages.service;

import com.uniservice.auth.entity.User;
import com.uniservice.bulkmessages.dto.BulkMessageDtos.*;
import com.uniservice.bulkmessages.entity.*;
import com.uniservice.bulkmessages.repository.BulkMessageDeliveryRepository;
import com.uniservice.bulkmessages.repository.BulkMessageRepository;
import com.uniservice.bulkmessages.sms.SmsProperties;
import com.uniservice.bulkmessages.sms.SmsSegments;
import com.uniservice.bulkmessages.sms.SmsSender;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/** HR's side of bulk messages: compose, preview, send or schedule, follow up and retry. */
@Service
@RequiredArgsConstructor
public class BulkMessageService {

    public static final long MAX_ATTACHMENT_BYTES = 5L * 1024 * 1024;
    static final Duration LONGEST_SCHEDULE = Duration.ofDays(366);

    private final BulkMessageRepository messages;
    private final BulkMessageDeliveryRepository deliveries;
    private final OrgUnitRepository orgUnits;
    private final StaffProfileRepository staffProfiles;
    private final BulkAudience audience;
    private final FileStorageService files;
    private final MailProperties mail;
    private final SmsProperties smsProps;
    private final SmsSender sms;
    private final BulkMessageDispatcher dispatcher;
    private final Clock clock;

    public Settings settings() {
        return new Settings(mail.isConfigured(), sms.name(), sms.delivers(), smsProps.getMaxSegments(),
                Placeholders.NAMES, MAX_ATTACHMENT_BYTES);
    }

    @Transactional(readOnly = true)
    public List<UnitOption> units() {
        return orgUnits.findAll().stream()
                .filter(u -> u.getStatus() == OrgUnitStatus.ACTIVE)
                .map(u -> new UnitOption(u.getId(), u.getName(), u.getType() == null ? null : u.getType().name()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Serving staff whose name or staff number contains the search text, for hand-picking recipients. */
    @Transactional(readOnly = true)
    public List<StaffOption> searchStaff(String q) {
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (needle.length() < 2) return List.of();
        return staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .filter(s -> Placeholders.staffName(s).toLowerCase(Locale.ROOT).contains(needle)
                        || (s.getStaffNumber() != null && s.getStaffNumber().toLowerCase(Locale.ROOT).contains(needle)))
                .sorted(Comparator.comparing(Placeholders::staffName, String.CASE_INSENSITIVE_ORDER))
                .limit(25)
                .map(BulkMessageService::staffOption)
                .toList();
    }

    @Transactional
    public AttachmentInfo uploadAttachment(MultipartFile file, User user) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose a file to attach");
        if (file.getSize() > MAX_ATTACHMENT_BYTES) throw new IllegalArgumentException("The attachment must be 5 MB or smaller");
        StoredDocument doc = files.store(file, user);
        return new AttachmentInfo(doc.getStorageKey(), doc.getOriginalFilename(), doc.getSizeBytes());
    }

    @Transactional(readOnly = true)
    public Preview preview(ComposeRequest req) {
        Resolved r = resolve(req);
        return preview(req, r);
    }

    private Preview preview(ComposeRequest req, Resolved r) {
        int withEmail = 0, missingEmail = 0, withPhone = 0, missingPhone = 0, optedOut = 0;
        SmsSegments longest = SmsSegments.of("");
        for (StaffProfile s : r.recipients) {
            if (BulkAudience.optedOut(s)) { optedOut++; continue; }
            if (req.sendEmail()) { if (BulkAudience.email(s) != null) withEmail++; else missingEmail++; }
            if (req.sendSms()) {
                if (BulkAudience.phone(s) != null) withPhone++; else missingPhone++;
                SmsSegments seg = SmsSegments.of(Placeholders.fill(req.smsText(), s));
                if (seg.characters() > longest.characters()) longest = seg;
            }
        }
        SmsInfo smsInfo = req.sendSms() ? new SmsInfo(longest.characters(), longest.segments(), longest.unicode(),
                longest.perSegment(), smsProps.getMaxSegments()) : null;
        StaffProfile who = r.recipients.stream()
                .filter(s -> req.previewStaffId() != null && req.previewStaffId().equals(s.getId()))
                .findFirst().orElse(r.recipients.isEmpty() ? null : r.recipients.get(0));
        Sample sample = who == null ? null : new Sample(who.getId(), Placeholders.staffName(who), BulkAudience.email(who),
                BulkAudience.phone(who), Placeholders.fill(req.subject().trim(), who), Placeholders.fill(req.body().strip(), who),
                req.sendSms() ? Placeholders.fill(req.smsText().strip(), who) : null);
        return new Preview(r.label, r.recipients.size(), withEmail, missingEmail, withPhone, missingPhone, optedOut,
                smsInfo, sample);
    }

    /** Saves the message and starts sending in the background, or holds it until {@code scheduledFor}. */
    @Transactional
    public MessageSummary send(ComposeRequest req, User user) {
        Resolved r = resolve(req);
        if (r.recipients.isEmpty()) throw new IllegalArgumentException("No serving staff match these recipients");
        if (req.sendSms()) {
            Preview p = preview(req, r);
            if (p.sms() != null && p.sms().segments() > smsProps.getMaxSegments()) {
                throw new IllegalArgumentException("The SMS is too long: " + p.sms().segments() + " segments for at least one "
                        + "person, and the most allowed is " + smsProps.getMaxSegments() + ". Shorten it.");
            }
        }
        StoredDocument attachment = null;
        if (req.attachmentKey() != null && !req.attachmentKey().isBlank()) {
            if (!req.sendEmail()) throw new IllegalArgumentException("Attachments go with email only; choose email or remove it");
            attachment = files.findMetadata(req.attachmentKey().trim());
        }
        Instant now = clock.instant();
        Instant at = req.scheduledFor();
        boolean later = at != null && at.isAfter(now.plusSeconds(60));
        if (at != null && later && at.isAfter(now.plus(LONGEST_SCHEDULE))) {
            throw new IllegalArgumentException("A message can be scheduled at most a year ahead");
        }
        AudienceRequest a = req.audience();
        BulkMessage m = BulkMessage.builder()
                .subject(req.subject().trim())
                .body(req.body().strip())
                .smsText(req.sendSms() ? req.smsText().strip() : null)
                .sendEmail(req.sendEmail())
                .sendSms(req.sendSms())
                .audienceCategory(r.chosen.isEmpty() ? a.category() : null)
                .gradeMin(r.chosen.isEmpty() ? a.gradeMin() : null)
                .gradeMax(r.chosen.isEmpty() ? a.gradeMax() : null)
                .units(r.chosen.isEmpty() ? new HashSet<>(r.units) : new HashSet<>())
                .chosenStaff(new HashSet<>(r.chosen))
                .audienceLabel(r.label)
                .attachment(attachment)
                .status(later ? BulkMessageStatus.SCHEDULED : BulkMessageStatus.QUEUED)
                .scheduledFor(later ? at : null)
                .requestedBy(displayName(user))
                .requestedByUser(user)
                .build();
        m = messages.save(m);
        if (!later) startAfterCommit();
        return summary(m, Map.of());
    }

    @Transactional(readOnly = true)
    public List<MessageSummary> list() {
        List<BulkMessage> all = messages.findTop200ByOrderByCreatedAtDesc();
        Map<Long, Map<DeliveryChannel, long[]>> counts = counts(all.stream().map(BulkMessage::getId).toList());
        return all.stream().map(m -> summary(m, counts.getOrDefault(m.getId(), Map.of()))).toList();
    }

    @Transactional(readOnly = true)
    public MessageDetail detail(Long id) {
        BulkMessage m = find(id);
        List<DeliveryRow> rows = deliveries.findByMessageOrderByIdAsc(m).stream().map(d -> new DeliveryRow(d.getId(),
                Placeholders.staffName(d.getStaff()), d.getStaff().getStaffNumber(),
                d.getStaff().getOrgUnit() == null ? null : d.getStaff().getOrgUnit().getName(), d.getChannel(),
                d.getAddress(), d.getStatus(), d.getReason(), d.getSegments(), d.getAttempts(), d.getLastAttemptAt(),
                d.getSentAt())).toList();
        return new MessageDetail(summary(m, counts(List.of(m.getId())).getOrDefault(m.getId(), Map.of())),
                m.getBody(), m.getSmsText(), rows);
    }

    /** Puts every failed delivery back in the queue and starts sending again. */
    @Transactional
    public MessageSummary retryFailed(Long id) {
        BulkMessage m = find(id);
        if (m.getStatus() == BulkMessageStatus.CANCELLED || m.getStatus() == BulkMessageStatus.SCHEDULED) {
            throw new IllegalArgumentException("This message has not been sent");
        }
        List<BulkMessageDelivery> failed = deliveries.findByMessageAndStatus(m, DeliveryStatus.FAILED);
        if (failed.isEmpty()) throw new IllegalArgumentException("Nothing failed, so there is nothing to retry");
        if (m.isSendEmail() && failed.stream().anyMatch(d -> d.getChannel() == DeliveryChannel.EMAIL) && !mail.isConfigured()) {
            throw new IllegalArgumentException("Email is not set up on this server, so failed emails cannot be retried yet");
        }
        for (BulkMessageDelivery d : failed) {
            d.setStatus(DeliveryStatus.PENDING);
            d.setReason(null);
        }
        deliveries.saveAll(failed);
        if (m.getStatus() == BulkMessageStatus.SENT) {
            m.setStatus(BulkMessageStatus.SENDING);
            m.setFinishedAt(null);
        }
        startAfterCommit();
        return summary(m, counts(List.of(m.getId())).getOrDefault(m.getId(), Map.of()));
    }

    @Transactional
    public MessageSummary cancel(Long id, User user) {
        BulkMessage m = find(id);
        if (m.getStatus() != BulkMessageStatus.SCHEDULED) {
            throw new IllegalArgumentException("Only a scheduled message that has not started can be cancelled");
        }
        m.setStatus(BulkMessageStatus.CANCELLED);
        m.setCancelledAt(clock.instant());
        m.setCancelledBy(displayName(user));
        return summary(m, Map.of());
    }

    // ---- helpers ----

    private record Resolved(List<OrgUnit> units, List<StaffProfile> chosen, List<StaffProfile> recipients, String label) {}

    private Resolved resolve(ComposeRequest req) {
        if (!req.sendEmail() && !req.sendSms()) throw new IllegalArgumentException("Choose email, SMS or both");
        if (req.sendEmail() && !mail.isConfigured()) {
            throw new IllegalArgumentException("Email is not set up on this server. Send by SMS, or ask the system "
                    + "administrator to turn on email (app.mail.*)");
        }
        if (req.sendSms() && (req.smsText() == null || req.smsText().isBlank())) {
            throw new IllegalArgumentException("Write the SMS text");
        }
        Placeholders.check(req.subject(), "subject");
        Placeholders.check(req.body(), "message");
        Placeholders.check(req.smsText(), "SMS text");
        AudienceRequest a = req.audience();
        if (a.gradeMin() != null && a.gradeMax() != null && a.gradeMin() > a.gradeMax()) {
            throw new IllegalArgumentException("The lowest grade level is above the highest");
        }
        List<Long> unitIds = a.unitIds() == null ? List.of() : a.unitIds().stream().filter(Objects::nonNull).distinct().toList();
        List<OrgUnit> units = unitIds.isEmpty() ? List.of() : orgUnits.findAllById(unitIds);
        if (units.size() != unitIds.size()) throw new IllegalArgumentException("One of the chosen units no longer exists");
        List<Long> staffIds = a.staffIds() == null ? List.of() : a.staffIds().stream().filter(Objects::nonNull).distinct().toList();
        List<StaffProfile> recipients = audience.resolve(a.category(), units, a.gradeMin(), a.gradeMax(), staffIds);
        List<StaffProfile> chosen = staffIds.isEmpty() ? List.of() : recipients;
        if (!staffIds.isEmpty() && chosen.size() != staffIds.size()) {
            throw new IllegalArgumentException("Some of the chosen staff are no longer serving; remove them and try again");
        }
        String label = BulkAudience.label(a.category(), units, a.gradeMin(), a.gradeMax(), staffIds.size());
        return new Resolved(units, chosen, recipients, label);
    }

    private void startAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatcher.kick();
                }
            });
        } else {
            dispatcher.kick();
        }
    }

    private Map<Long, Map<DeliveryChannel, long[]>> counts(List<Long> ids) {
        Map<Long, Map<DeliveryChannel, long[]>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (Object[] row : deliveries.countsFor(ids)) {
            long[] c = out.computeIfAbsent(((Number) row[0]).longValue(), k -> new EnumMap<>(DeliveryChannel.class))
                    .computeIfAbsent((DeliveryChannel) row[1], k -> new long[4]);
            c[((DeliveryStatus) row[2]).ordinal()] += ((Number) row[3]).longValue();
        }
        return out;
    }

    private static Counts counts(long[] c) {
        if (c == null) return Counts.NONE;
        return new Counts(c[0] + c[1] + c[2] + c[3], c[DeliveryStatus.PENDING.ordinal()], c[DeliveryStatus.SENT.ordinal()],
                c[DeliveryStatus.FAILED.ordinal()], c[DeliveryStatus.SKIPPED.ordinal()]);
    }

    private static MessageSummary summary(BulkMessage m, Map<DeliveryChannel, long[]> counts) {
        return new MessageSummary(m.getId(), m.getSubject(), m.isSendEmail(), m.isSendSms(), m.getAudienceLabel(),
                m.getStatus(), m.getScheduledFor(), m.getCreatedAt(), m.getStartedAt(), m.getFinishedAt(), m.getRequestedBy(),
                m.getAttachment() == null ? null : m.getAttachment().getOriginalFilename(), m.getSmsProvider(),
                m.isSendEmail() ? counts(counts.get(DeliveryChannel.EMAIL)) : null,
                m.isSendSms() ? counts(counts.get(DeliveryChannel.SMS)) : null);
    }

    private static StaffOption staffOption(StaffProfile s) {
        return new StaffOption(s.getId(), Placeholders.staffName(s), s.getStaffNumber(),
                s.getOrgUnit() == null ? null : s.getOrgUnit().getName());
    }

    static String displayName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private BulkMessage find(Long id) {
        return messages.findById(id).orElseThrow(() -> new NoSuchElementException("Message not found"));
    }
}
