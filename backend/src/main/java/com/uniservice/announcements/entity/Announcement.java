package com.uniservice.announcements.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * A notice to staff. With no units and no category it goes to everyone; units include their sub-units, and a
 * category narrows it to academic or non-academic staff.
 */
@Entity
@Table(name = "announcements")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Announcement extends BaseEntity {
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String body;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private AnnouncementCategory category;
    @Enumerated(EnumType.STRING) @Column(name = "audience_category", length = 20) private StaffCategory audienceCategory;
    @Column(name = "requires_acknowledgement", nullable = false) private boolean requiresAcknowledgement;
    @Column(nullable = false) private boolean pinned;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private AnnouncementStatus status = AnnouncementStatus.DRAFT;
    @Column(name = "expires_on") private LocalDate expiresOn;
    @Column(name = "published_at") private Instant publishedAt;
    @Column(name = "published_by") private String publishedBy;
    @Column(name = "withdrawn_at") private Instant withdrawnAt;
    @Column(name = "withdrawn_by") private String withdrawnBy;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "announcement_units",
            joinColumns = @JoinColumn(name = "announcement_id"),
            inverseJoinColumns = @JoinColumn(name = "org_unit_id"))
    @Builder.Default
    private Set<OrgUnit> units = new HashSet<>();

    public boolean isLiveOn(LocalDate day) {
        return status == AnnouncementStatus.PUBLISHED && (expiresOn == null || !expiresOn.isBefore(day));
    }
}
