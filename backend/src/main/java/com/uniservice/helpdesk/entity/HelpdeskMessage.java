package com.uniservice.helpdesk.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

/** One message on a ticket. Internal notes are written by HR for HR and are never shown to the staff member. */
@Entity
@Table(name = "helpdesk_messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HelpdeskMessage extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "ticket_id") private HelpdeskTicket ticket;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "author_id") private User author;
    @Column(name = "author_name", nullable = false) private String authorName;
    @Column(name = "from_hr", nullable = false) private boolean fromHr;
    @Column(nullable = false) private boolean internal;
    @Column(nullable = false, length = 4000) private String body;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "attachment_id") private StoredDocument attachment;
}
