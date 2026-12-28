package com.uniservice.research.entity;

import com.uniservice.core.common.BaseEntity;
import com.uniservice.staff.entity.StaffProfile;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A research grant or project. {@code recordedBy} entered it; staff investigators (one principal investigator at most)
 * are listed in {@code investigators}. {@code rateToNaira} is the exchange rate recorded on the grant (1 for NGN) and
 * is what the research office's naira totals use.
 */
@Entity
@Table(name = "research_grants")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ResearchGrant extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "recorded_by_id") private StaffProfile recordedBy;
    @Column(nullable = false, length = 300) private String title;
    @Column(nullable = false, length = 200) private String funder;
    @Enumerated(EnumType.STRING) @Column(name = "funder_type", nullable = false, length = 20) private FunderType funderType;
    @Column(nullable = false, precision = 18, scale = 2) private BigDecimal amount;
    @Column(nullable = false, length = 3) private String currency;
    @Column(name = "rate_to_naira", nullable = false, precision = 18, scale = 6) @Builder.Default private BigDecimal rateToNaira = BigDecimal.ONE;
    @Column(name = "start_date") private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private GrantStatus status;
    @Column(name = "external_pi_name", length = 200) private String externalPiName;
    @Column(length = 2000) private String description;

    @OneToMany(mappedBy = "grant", cascade = CascadeType.ALL, orphanRemoval = true) @OrderBy("id ASC")
    @Builder.Default private List<GrantInvestigator> investigators = new ArrayList<>();

    @OneToMany(mappedBy = "grant", cascade = CascadeType.ALL, orphanRemoval = true) @OrderBy("dueDate ASC, id ASC")
    @Builder.Default private List<GrantReport> reports = new ArrayList<>();

    public BigDecimal amountInNaira() {
        return amount.multiply(rateToNaira).setScale(2, RoundingMode.HALF_UP);
    }

    /** The staff principal investigator, if one of the investigators is. */
    public Optional<StaffProfile> staffPi() {
        return investigators.stream().filter(i -> i.getRole() == InvestigatorRole.PRINCIPAL_INVESTIGATOR)
                .map(GrantInvestigator::getStaffProfile).findFirst();
    }

    /** Who files the reports: the staff principal investigator, or whoever recorded the grant when the PI is not staff. */
    public StaffProfile reportingLead() {
        return staffPi().orElse(recordedBy);
    }

    public boolean isFunded() {
        return status == GrantStatus.AWARDED || status == GrantStatus.ONGOING || status == GrantStatus.COMPLETED;
    }
}
