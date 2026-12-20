package com.uniservice.announcements.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** One person having seen an announcement, and when they confirmed reading it, if it asked them to. */
@Entity
@Table(name = "announcement_reads")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AnnouncementRead extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "announcement_id") private Announcement announcement;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    @Column(name = "read_at", nullable = false) private Instant readAt;
    @Column(name = "acknowledged_at") private Instant acknowledgedAt;
}
