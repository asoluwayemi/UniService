package com.uniservice.feedback360.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Someone asked to rate a participant. It records only whether they have answered, never what they said. */
@Entity
@Table(name = "feedback360_raters")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackRater extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "participant_id") private FeedbackParticipant participant;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "rater_id") private User rater;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private RaterRelationship relationship;
    @Column(name = "added_by_supervisor", nullable = false) private boolean addedBySupervisor;
    @Column(name = "answered_at") private Instant answeredAt;
}
