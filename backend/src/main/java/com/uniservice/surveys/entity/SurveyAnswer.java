package com.uniservice.surveys.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** One answer: a choice index (yes/no: 0 yes, 1 no), a rating of 1 to 5, or free text. */
@Entity
@Table(name = "survey_answers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SurveyAnswer extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "response_id") private SurveyResponse response;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "question_id") private SurveyQuestion question;
    private Integer choice;
    private Integer rating;
    @Column(name = "text_value", columnDefinition = "TEXT") private String textValue;
}
