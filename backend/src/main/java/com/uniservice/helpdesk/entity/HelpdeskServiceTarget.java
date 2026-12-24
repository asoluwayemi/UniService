package com.uniservice.helpdesk.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

/** How quickly HR aims to reply to, and resolve, tickets of one category, in working days. */
@Entity
@Table(name = "helpdesk_service_targets")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HelpdeskServiceTarget extends BaseEntity {
    @Enumerated(EnumType.STRING) @Column(nullable = false, unique = true, length = 30) private HelpdeskCategory category;
    @Column(name = "first_reply_days", nullable = false) private int firstReplyDays;
    @Column(name = "resolution_days", nullable = false) private int resolutionDays;
}
