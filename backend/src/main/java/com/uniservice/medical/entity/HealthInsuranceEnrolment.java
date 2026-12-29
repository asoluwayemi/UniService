package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.YearMonth;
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
    /** The principal's card number; empty until the HMO issues it. */
    @Column(name = "membership_number", length = 100) private String membershipNumber;
    @Column(length = 100) private String plan;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    /** The scheme the member chose; empty for enrolments recorded before HR kept schemes. Only these are deducted. */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "health_scheme_id") private HealthScheme healthScheme;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "primary_provider_id") private HealthProvider primaryProvider;
    /** When the member moved to the current provider, for the scheme's provider-change rule. */
    @Column(name = "provider_since") private LocalDate providerSince;
    @Column(name = "self_enrolled", nullable = false) @Builder.Default private boolean selfEnrolled = false;
    @OneToMany(mappedBy = "enrolment", cascade = CascadeType.ALL, orphanRemoval = true) @OrderBy("id ASC") @Builder.Default
    private List<InsuranceDependant> dependants = new ArrayList<>();

    /** Whether the cover runs for at least part of the month. */
    public boolean coversAnyOf(YearMonth month) {
        return !startDate.isAfter(month.atEndOfMonth()) && (endDate == null || !endDate.isBefore(month.atDay(1)));
    }

    public boolean activeOn(LocalDate day) {
        return !startDate.isAfter(day) && (endDate == null || !endDate.isBefore(day));
    }

    /** Whether anyone on this enrolment is still waiting for a card number. */
    public boolean awaitingCards() {
        return membershipNumber == null || membershipNumber.isBlank()
                || dependants.stream().anyMatch(d -> d.getCardNumber() == null || d.getCardNumber().isBlank());
    }
}
