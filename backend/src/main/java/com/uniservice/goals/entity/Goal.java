package com.uniservice.goals.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "goals")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Goal extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "plan_id") private GoalPlan plan;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
    @Column(nullable = false, length = 200) private String title;
    @Column(length = 2000) private String description;
    @Column(nullable = false, length = 1000) private String measure;
    @Column(nullable = false) private int weight;
    @Column(name = "due_date", nullable = false) private LocalDate dueDate;
    @Column(name = "progress_percent", nullable = false) private int progressPercent;
    /** The supervisor's year-end rating, 1-5. */
    @Column(name = "supervisor_rating") private Integer supervisorRating;
}
