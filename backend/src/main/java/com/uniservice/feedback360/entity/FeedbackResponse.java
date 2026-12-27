package com.uniservice.feedback360.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * One set of answers about a participant. There is deliberately no link to who gave it, and its timestamps are
 * cleared, so it cannot be matched to a rater.
 */
@Entity
@Table(name = "feedback360_responses")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackResponse extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "participant_id") private FeedbackParticipant participant;
    @Column(name = "self_rating", nullable = false) private boolean selfRating;

    @OneToMany(mappedBy = "response", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<FeedbackAnswer> answers = new ArrayList<>();
}
