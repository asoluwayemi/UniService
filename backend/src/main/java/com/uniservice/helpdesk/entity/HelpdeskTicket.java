package com.uniservice.helpdesk.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A question or request a staff member sends to HR, and the conversation that follows. */
@Entity
@Table(name = "helpdesk_tickets")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HelpdeskTicket extends BaseEntity {
    @Column(nullable = false, unique = true, length = 30) private String reference;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private HelpdeskCategory category;
    @Column(nullable = false, length = 200) private String subject;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private TicketStatus status = TicketStatus.OPEN;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) @Builder.Default private TicketPriority priority = TicketPriority.NORMAL;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "assignee_id") private User assignee;
    @Column(name = "first_reply_due", nullable = false) private LocalDate firstReplyDue;
    @Column(name = "resolution_due", nullable = false) private LocalDate resolutionDue;
    @Column(name = "first_replied_at") private Instant firstRepliedAt;
    @Column(name = "resolved_at") private Instant resolvedAt;
    @Column(name = "resolved_by") private String resolvedBy;
    @Column(name = "closed_at") private Instant closedAt;
    @Column(name = "auto_closed", nullable = false) private boolean autoClosed;
    @Column(name = "reopen_count", nullable = false) private int reopenCount;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<HelpdeskMessage> messages = new ArrayList<>();

    public void addMessage(HelpdeskMessage m) {
        m.setTicket(this);
        messages.add(m);
    }
}
