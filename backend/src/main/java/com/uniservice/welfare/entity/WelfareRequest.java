package com.uniservice.welfare.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.storage.entity.StoredDocument;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A request for a welfare payment, raised by the staff member or by HR on their behalf. */
@Entity
@Table(name = "welfare_requests")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class WelfareRequest extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(name = "welfare_type", nullable = false, length = 30) private WelfareType welfareType;
    @Column(nullable = false, length = 1000) private String note;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "document_id") private StoredDocument document;
    @Column(name = "raised_by", nullable = false) private String raisedBy;
    @Column(name = "raised_by_hr", nullable = false) private boolean raisedByHr;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) @Builder.Default private WelfareStatus status = WelfareStatus.SUBMITTED;
    /** Set on approval: the amount to be paid. */
    @Column(precision = 14, scale = 2) private BigDecimal amount;
    @Column(name = "decided_by") private String decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "decision_note", length = 500) private String decisionNote;
    @Column(name = "paid_on") private LocalDate paidOn;
    @Column(name = "payment_reference", length = 100) private String paymentReference;
    @Column(name = "paid_by") private String paidBy;
}
