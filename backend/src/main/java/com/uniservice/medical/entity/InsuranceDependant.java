package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "insurance_dependants")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class InsuranceDependant extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "enrolment_id") private HealthInsuranceEnrolment enrolment;
    @Column(name = "full_name", nullable = false, length = 200) private String fullName;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private DependantRelationship relationship;
    @Column(name = "date_of_birth") private LocalDate dateOfBirth;
    /** The dependant's own card number, once issued. */
    @Column(name = "card_number", length = 100) private String cardNumber;
}
