package com.uniservice.committees.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "committee_action_items")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CommitteeActionItem extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "meeting_id") private CommitteeMeeting meeting;
    @Column(nullable = false, length = 1000) private String description;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "owner_profile_id") private StaffProfile owner;
    @Column(name = "due_on") private LocalDate dueOn;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default
    private ActionItemStatus status = ActionItemStatus.OPEN;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "completed_by") private String completedBy;
}
