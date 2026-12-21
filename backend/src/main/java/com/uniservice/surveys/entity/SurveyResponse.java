package com.uniservice.surveys.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * One set of answers. For an anonymous survey {@code user}, {@code submittedAt} and the audit fields stay empty, so
 * nothing links the answers to the person or to the moment they took part.
 */
@Entity
@Table(name = "survey_responses")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SurveyResponse extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "survey_id") private Survey survey;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private User user;
    @Column(name = "submitted_at") private Instant submittedAt;

    @OneToMany(mappedBy = "response", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<SurveyAnswer> answers = new ArrayList<>();
}
