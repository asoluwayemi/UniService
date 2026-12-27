package com.uniservice.visitors.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Someone security has barred from entry, with the reason. Matched by name or phone number at the desk. */
@Entity
@Table(name = "visitor_denied")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class DeniedVisitor extends BaseEntity {
    @Column(name = "full_name", nullable = false, length = 150) private String fullName;
    @Column(length = 30) private String phone;
    @Column(nullable = false, length = 300) private String reason;
    @Column(nullable = false) @Builder.Default private boolean active = true;
    @Column(name = "added_by", nullable = false, length = 150) private String addedBy;
    @Column(name = "removed_by", length = 150) private String removedBy;
    @Column(name = "removed_at") private Instant removedAt;
}
