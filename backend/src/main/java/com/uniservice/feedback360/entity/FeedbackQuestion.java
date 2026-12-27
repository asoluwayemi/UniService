package com.uniservice.feedback360.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "feedback360_questions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackQuestion extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "round_id") private FeedbackRound round;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
    @Column(nullable = false, length = 300) private String text;
}
