package com.uniservice.surveys.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "survey_questions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SurveyQuestion extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "survey_id") private Survey survey;
    @Column(nullable = false) private int position;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private QuestionType type;
    @Column(nullable = false, length = 500) private String prompt;
    @Column(nullable = false) private boolean required;

    /** The choices of a single- or multiple-choice question, in order; empty for the other types. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "survey_question_options", joinColumns = @JoinColumn(name = "question_id"))
    @OrderColumn(name = "position")
    @Column(name = "label", nullable = false, length = 300)
    @Builder.Default
    private List<String> options = new ArrayList<>();
}
