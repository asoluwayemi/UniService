package com.uniservice.succession.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.training.entity.TrainingProgram;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** Something planned to make a successor ready: a training programme, an acting appointment, mentoring and so on. */
@Entity
@Table(name = "succession_development_actions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DevelopmentAction extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "successor_id", nullable = false) private Successor successor;
    @Enumerated(EnumType.STRING) @Column(name = "action_type", nullable = false, length = 20) private ActionType type;
    @Column(nullable = false, length = 500) private String description;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "training_program_id") private TrainingProgram trainingProgram;
    @Column(name = "start_date") private LocalDate startDate;
    @Column(name = "due_date") private LocalDate dueDate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private ActionStatus status = ActionStatus.PLANNED;
}
