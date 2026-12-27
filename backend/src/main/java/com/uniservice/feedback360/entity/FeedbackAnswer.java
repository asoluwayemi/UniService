package com.uniservice.feedback360.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "feedback360_answers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackAnswer extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "response_id") private FeedbackResponse response;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "question_id") private FeedbackQuestion question;
    @Column(nullable = false) private int score;
    @Column(length = 2000) private String comment;
}
