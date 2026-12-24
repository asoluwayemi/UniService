package com.uniservice.bulkmessages.dto;

import com.uniservice.bulkmessages.entity.BulkMessageStatus;
import com.uniservice.bulkmessages.entity.DeliveryChannel;
import com.uniservice.bulkmessages.entity.DeliveryStatus;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class BulkMessageDtos {
    private BulkMessageDtos() {}

    /**
     * Who a message is for. Hand-picked staff ({@code staffIds}), when any, are the whole audience; otherwise every
     * serving staff member who matches all the filters set. No filters means all serving staff.
     */
    public record AudienceRequest(StaffCategory category, List<Long> unitIds, Integer gradeMin, Integer gradeMax,
                                  List<Long> staffIds) {}

    /** A message to preview or send. {@code scheduledFor} in the future holds it until then. */
    public record ComposeRequest(
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 20000) String body,
            @Size(max = 1000) String smsText,
            boolean sendEmail,
            boolean sendSms,
            @NotNull @Valid AudienceRequest audience,
            String attachmentKey,
            Instant scheduledFor,
            /** Whose copy to show in the preview; the first recipient when empty. */
            Long previewStaffId) {}

    /** What the server can send, for the compose screen. Never includes keys or passwords. */
    public record Settings(boolean emailConfigured, String smsProvider, boolean smsDelivers, int smsMaxSegments,
                           List<String> placeholders, long maxAttachmentBytes) {}

    public record UnitOption(Long id, String name, String type) {}

    public record StaffOption(Long id, String name, String staffNumber, String unitName) {}

    public record AttachmentInfo(String key, String filename, long sizeBytes) {}

    public record SmsInfo(int characters, int segments, boolean unicode, int perSegment, int maxSegments) {}

    public record Sample(Long staffId, String staffName, String email, String phone, String subject, String body,
                         String smsText) {}

    /**
     * What sending would do now. {@code missingEmail} and {@code missingPhone} count people without a usable address
     * for a chosen channel; {@code optedOut} have turned notifications off and are skipped. {@code sms} describes the
     * longest SMS any recipient would get.
     */
    public record Preview(String audienceLabel, int recipients, int withEmail, int missingEmail, int withPhone,
                          int missingPhone, int optedOut, SmsInfo sms, Sample sample) {}

    public record Counts(long total, long pending, long sent, long failed, long skipped) {
        public static final Counts NONE = new Counts(0, 0, 0, 0, 0);
    }

    public record MessageSummary(Long id, String subject, boolean sendEmail, boolean sendSms, String audienceLabel,
                                 BulkMessageStatus status, Instant scheduledFor, Instant createdAt, Instant startedAt,
                                 Instant finishedAt, String requestedBy, String attachmentName, String smsProvider,
                                 Counts email, Counts sms) {}

    public record DeliveryRow(Long id, String staffName, String staffNumber, String unitName, DeliveryChannel channel,
                              String address, DeliveryStatus status, String reason, Integer segments, int attempts,
                              Instant lastAttemptAt, Instant sentAt) {}

    public record MessageDetail(MessageSummary summary, String body, String smsText, List<DeliveryRow> deliveries) {}
}
