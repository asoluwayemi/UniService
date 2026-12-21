package com.uniservice.property.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** An item issued to a staff member; open (still held) until {@code returnedOn} is set. */
@Entity
@Table(name = "property_assignments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PropertyAssignment extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "item_id") private PropertyItem item;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Column(name = "issued_on", nullable = false) private LocalDate issuedOn;
    @Enumerated(EnumType.STRING) @Column(name = "condition_out", nullable = false, length = 20) private PropertyCondition conditionOut;
    @Column(name = "expected_return_on") private LocalDate expectedReturnOn;
    @Column(name = "issue_notes", length = 1000) private String issueNotes;
    @Column(name = "issued_by", nullable = false) private String issuedBy;
    @Column(name = "returned_on") private LocalDate returnedOn;
    @Enumerated(EnumType.STRING) @Column(name = "condition_in", length = 20) private PropertyCondition conditionIn;
    /** What became of the item when the loan closed: back in store, sent for repair, or lost while held. */
    @Enumerated(EnumType.STRING) @Column(name = "return_outcome", length = 20) private PropertyStatus returnOutcome;
    @Column(name = "return_notes", length = 1000) private String returnNotes;
    @Column(name = "received_by") private String receivedBy;

    public boolean isOpen() { return returnedOn == null; }
}
