package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One line of a member's savings statement. Amounts are positive; the type says which way they move. */
@Entity
@Table(name = "cooperative_ledger_entries")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LedgerEntry extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "membership_id") private CooperativeMembership membership;
    @Enumerated(EnumType.STRING) @Column(name = "entry_type", nullable = false, length = 20) private EntryType entryType;
    /** Payroll month (yyyy-MM) for payroll entries. */
    @Column(length = 7) private String period;
    @Column(name = "entry_date", nullable = false) private LocalDate entryDate;
    @Column(nullable = false, precision = 14, scale = 2) private BigDecimal amount;
    @Column(name = "payroll_run_id") private Long payrollRunId;
    @Column(name = "request_id") private Long requestId;
    @Column(length = 255) private String note;
}
