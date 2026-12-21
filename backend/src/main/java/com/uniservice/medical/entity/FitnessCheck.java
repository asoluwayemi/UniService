package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** A fitness-for-duty check. {@code clinicalNotes} is for medical staff only; HR sees the outcome and restrictions. */
@Entity
@Table(name = "fitness_checks")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FitnessCheck extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id") private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(name = "check_type", nullable = false, length = 30) private FitnessCheckType checkType;
    @Column(name = "check_date", nullable = false) private LocalDate checkDate;
    @Column(nullable = false, length = 200) private String examiner;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private FitnessOutcome outcome;
    @Column(length = 1000) private String restrictions;
    @Column(name = "review_date") private LocalDate reviewDate;
    @Column(name = "next_due_date") private LocalDate nextDueDate;
    @Column(name = "clinical_notes", length = 4000) private String clinicalNotes;
    /** Set once a later check for the same person is recorded, so only the latest check's due date counts. */
    @Column(nullable = false) @Builder.Default private boolean superseded = false;
}
