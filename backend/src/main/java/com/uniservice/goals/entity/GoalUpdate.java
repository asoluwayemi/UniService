package com.uniservice.goals.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

/** A progress update by the staff member (with a percent and optional evidence) or a comment by the supervisor. */
@Entity
@Table(name = "goal_updates")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class GoalUpdate extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "goal_id") private Goal goal;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "author_id") private User author;
    @Column(name = "by_supervisor", nullable = false) private boolean bySupervisor;
    private Integer percent;
    @Column(nullable = false, length = 2000) private String note;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "document_id") private StoredDocument document;
}
