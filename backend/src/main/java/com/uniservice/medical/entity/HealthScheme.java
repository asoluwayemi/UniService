package com.uniservice.medical.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * A health insurance scheme HR offers (NHIS or an HMO plan): how the monthly premium is worked out, what part of it
 * staff pay, how many dependants it covers and how often a member may change provider.
 */
@Entity
@Table(name = "health_schemes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HealthScheme extends BaseEntity {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Column(nullable = false, unique = true, length = 150) private String name;
    @Enumerated(EnumType.STRING) @Column(name = "scheme_type", nullable = false, length = 20) private InsuranceScheme schemeType;
    @Column(name = "hmo_name", length = 200) private String hmoName;
    @Column(length = 100) private String plan;
    @Column(length = 1000) private String description;
    @Enumerated(EnumType.STRING) @Column(name = "premium_basis", nullable = false, length = 20) private PremiumBasis premiumBasis;
    /** Naira a month for {@link PremiumBasis#FIXED}; percent of monthly basic for {@link PremiumBasis#PERCENT_OF_BASIC}. */
    @Column(name = "premium_value", nullable = false, precision = 14, scale = 4) private BigDecimal premiumValue;
    /** The part of the premium deducted from the member's pay; the university pays the rest. */
    @Column(name = "employee_share_percent", nullable = false, precision = 5, scale = 2) private BigDecimal employeeSharePercent;
    @Column(name = "max_spouses", nullable = false) @Builder.Default private int maxSpouses = 1;
    @Column(name = "max_children", nullable = false) @Builder.Default private int maxChildren = 4;
    /** Children are covered up to and including this age; null for no age limit. */
    @Column(name = "max_child_age") private Integer maxChildAge;
    /** Parents and other dependants; most schemes allow none. */
    @Column(name = "max_other_dependants", nullable = false) @Builder.Default private int maxOtherDependants = 0;
    /** Months a member must stay with a provider before changing; 0 lets them change at any time. */
    @Column(name = "provider_change_months", nullable = false) @Builder.Default private int providerChangeMonths = 12;
    @Column(name = "effective_from", nullable = false) private LocalDate effectiveFrom;
    @Column(name = "effective_to") private LocalDate effectiveTo;
    @Column(nullable = false) @Builder.Default private boolean active = true;
    @ManyToMany
    @JoinTable(name = "health_scheme_providers", joinColumns = @JoinColumn(name = "scheme_id"),
            inverseJoinColumns = @JoinColumn(name = "provider_id"))
    @Builder.Default
    private Set<HealthProvider> providers = new HashSet<>();

    /** Whether the scheme is in force for at least part of the month. */
    public boolean inForceDuring(YearMonth month) {
        return !effectiveFrom.isAfter(month.atEndOfMonth()) && (effectiveTo == null || !effectiveTo.isBefore(month.atDay(1)));
    }

    public boolean openOn(LocalDate day) {
        return active && !effectiveFrom.isAfter(day) && (effectiveTo == null || !effectiveTo.isBefore(day));
    }

    public boolean accredits(HealthProvider provider) {
        return provider != null && provider.isActive() && providers.stream().anyMatch(p -> p.getId() != null && p.getId().equals(provider.getId()));
    }

    /** The whole monthly premium for one member (dependants within the limit are covered at no extra cost). */
    public BigDecimal monthlyPremium(BigDecimal monthlyBasic) {
        BigDecimal premium = premiumBasis == PremiumBasis.FIXED ? premiumValue
                : (monthlyBasic == null ? BigDecimal.ZERO : monthlyBasic).multiply(premiumValue).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return premium.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal employeeShare(BigDecimal monthlyBasic) {
        return monthlyPremium(monthlyBasic).multiply(employeeSharePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    public BigDecimal employerShare(BigDecimal monthlyBasic) {
        return monthlyPremium(monthlyBasic).subtract(employeeShare(monthlyBasic));
    }

    public record Person(DependantRelationship relationship, LocalDate dateOfBirth) {}

    /** Throws if the dependants are more than the scheme covers, or a child is past the age limit. */
    public void checkDependants(Collection<Person> people, LocalDate today) {
        long spouses = people.stream().filter(p -> p.relationship() == DependantRelationship.SPOUSE).count();
        long children = people.stream().filter(p -> p.relationship() == DependantRelationship.CHILD).count();
        long others = people.size() - spouses - children;
        if (spouses > maxSpouses) {
            throw new IllegalArgumentException(name + " covers " + (maxSpouses == 0 ? "no spouse" : "at most " + maxSpouses + (maxSpouses == 1 ? " spouse" : " spouses")));
        }
        if (children > maxChildren) {
            throw new IllegalArgumentException(name + " covers at most " + maxChildren + (maxChildren == 1 ? " child" : " children"));
        }
        if (others > maxOtherDependants) {
            throw new IllegalArgumentException(maxOtherDependants == 0 ? name + " covers only a spouse and children"
                    : name + " covers at most " + maxOtherDependants + " other dependants");
        }
        if (maxChildAge != null) {
            for (Person p : people) {
                if (p.relationship() == DependantRelationship.CHILD && p.dateOfBirth() != null
                        && Period.between(p.dateOfBirth(), today).getYears() > maxChildAge) {
                    throw new IllegalArgumentException(name + " covers children up to the age of " + maxChildAge);
                }
            }
        }
    }
}
