package com.uniservice.roster.entity;

import com.uniservice.auth.entity.User;
import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * A request to hand a shift to a colleague, optionally taking one of the colleague's shifts in exchange. Requester and
 * colleague are kept as they were asked, so the record still reads right after the shifts have changed hands.
 */
@Entity
@Table(name = "roster_shift_swaps")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ShiftSwap extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "shift_id") private RosterShift shift;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "colleague_shift_id") private RosterShift colleagueShift;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "requester_id") private StaffProfile requester;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "colleague_id") private StaffProfile colleague;
    @Column(nullable = false, length = 500) private String reason;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) @Builder.Default private SwapStatus status = SwapStatus.PENDING_COLLEAGUE;
    @Column(name = "colleague_comment", length = 500) private String colleagueComment;
    @Column(name = "colleague_responded_at") private Instant colleagueRespondedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "decided_by_id") private User decidedBy;
    @Column(name = "decision_comment", length = 500) private String decisionComment;
    @Column(name = "decided_at") private Instant decidedAt;
}
