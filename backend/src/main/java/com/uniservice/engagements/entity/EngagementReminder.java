package com.uniservice.engagements.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** Records that the N-days-before-end reminder for an engagement went out, so it is sent only once. */
@Entity
@Table(name = "staff_engagement_reminders")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EngagementReminder extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "engagement_id") private Engagement engagement;
    @Column(name = "days_before", nullable = false) private int daysBefore;
    @Column(name = "sent_on", nullable = false) private LocalDate sentOn;
}
