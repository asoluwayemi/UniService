package com.uniservice.separation.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "exit_clearance_tasks")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExitClearanceTask extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "separation_request_id", nullable = false)
    private SeparationRequest separationRequest;
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, length = 100) private String department;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private ClearanceStatus status = ClearanceStatus.PENDING;
    @Column(length = 1000) private String notes;
    @Column(name = "completed_by") private String completedBy;
    @Column(name = "completed_at") private Instant completedAt;
}
