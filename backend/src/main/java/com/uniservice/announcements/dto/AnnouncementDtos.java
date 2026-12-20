package com.uniservice.announcements.dto;

import com.uniservice.announcements.entity.AnnouncementCategory;
import com.uniservice.announcements.entity.AnnouncementStatus;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class AnnouncementDtos {
    private AnnouncementDtos() {}

    /** Saves a draft, or publishes it straight away when {@code publish} is true. */
    public record AnnouncementRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String body,
            @NotNull AnnouncementCategory category,
            StaffCategory audienceCategory,
            List<Long> unitIds,
            boolean requiresAcknowledgement,
            boolean pinned,
            LocalDate expiresOn,
            boolean publish) {}

    public record UnitOption(Long id, String name, String type) {}

    public record ManagedAnnouncement(Long id, String title, String body, AnnouncementCategory category,
                                      StaffCategory audienceCategory, List<UnitOption> units, String audienceLabel,
                                      boolean requiresAcknowledgement, boolean pinned, AnnouncementStatus status,
                                      LocalDate expiresOn, boolean expired, Instant createdAt, Instant publishedAt,
                                      String publishedBy, Instant withdrawnAt, String withdrawnBy,
                                      long readCount, long acknowledgedCount) {}

    public record ReaderRow(String staffName, String staffNumber, String unitName, Instant readAt, Instant acknowledgedAt) {}

    /** Who an announcement reached: everyone currently in its audience, with when they read and confirmed it. */
    public record Report(Long announcementId, String title, boolean requiresAcknowledgement, int audienceSize,
                         long readCount, long acknowledgedCount, List<ReaderRow> readers) {}

    public record FeedItem(Long id, String title, String body, AnnouncementCategory category, String audienceLabel,
                           boolean pinned, boolean requiresAcknowledgement, Instant publishedAt, String publishedBy,
                           LocalDate expiresOn, boolean read, Instant acknowledgedAt) {}

    public record Feed(List<FeedItem> items, long unread, long toAcknowledge) {}
}
