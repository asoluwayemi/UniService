package com.uniservice.surveys.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** That a person has answered a survey, so they answer only once. It does not point to their answers. */
@Entity
@Table(name = "survey_participations")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SurveyParticipation extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "survey_id") private Survey survey;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    @Column(name = "responded_at", nullable = false) private Instant respondedAt;
}
