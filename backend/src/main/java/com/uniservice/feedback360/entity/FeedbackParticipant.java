package com.uniservice.feedback360.entity;

import com.uniservice.appraisal.entity.AppraisalForm;
import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/** One person receiving feedback in a round. */
@Entity
@Table(name = "feedback360_participants")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedbackParticipant extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "round_id") private FeedbackRound round;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "subject_id") private StaffProfile subject;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "supervisor_id") private User supervisor;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private ParticipantStatus status = ParticipantStatus.NOMINATING;
    @Column(name = "supervisor_comment", length = 1000) private String supervisorComment;
    /** The appraisal this report is attached to, if any. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "appraisal_form_id") private AppraisalForm appraisalForm;

    @OneToMany(mappedBy = "participant", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<FeedbackRater> raters = new ArrayList<>();
}
