package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One member of staff's NHIS/HMO enrolment and the dependants it covers. */
@Entity
@Table(name = "health_insurance_enrolments")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HealthInsuranceEnrolment extends BaseEntity {
    @OneToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "staff_profile_id", unique = true) private StaffProfile staffProfile;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private InsuranceScheme scheme;
    @Column(name = "hmo_name", length = 200) private String hmoName;
    @Column(name = "membership_number", nullable = false, length = 100) private String membershipNumber;
    @Column(length = 100) private String plan;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @OneToMany(mappedBy = "enrolment", cascade = CascadeType.ALL, orphanRemoval = true) @OrderBy("id ASC") @Builder.Default
    private List<InsuranceDependant> dependants = new ArrayList<>();
}
