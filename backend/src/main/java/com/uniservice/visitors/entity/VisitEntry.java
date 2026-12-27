package com.uniservice.visitors.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One arrival at the desk: when the visitor came and left, the ID they showed and the badge they were given. */
@Entity
@Table(name = "visitor_entries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VisitEntry extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "visit_id") private Visit visit;
    @Column(name = "checked_in_at", nullable = false) private Instant checkedInAt;
    @Column(name = "checked_out_at") private Instant checkedOutAt;
    @Enumerated(EnumType.STRING) @Column(name = "id_type", nullable = false, length = 30) private IdType idType;
    @Column(name = "badge_number", nullable = false, length = 30) private String badgeNumber;
    @Basic(fetch = FetchType.LAZY) @Column(columnDefinition = "bytea") private byte[] photo;
    @Column(name = "checked_in_by", nullable = false, length = 150) private String checkedInBy;
    @Column(name = "checked_out_by", length = 150) private String checkedOutBy;
    @Column(name = "denied_override_reason", length = 300) private String deniedOverrideReason;

    public boolean onSite() { return checkedOutAt == null; }
    public boolean hasPhoto() { return photo != null && photo.length > 0; }
}
