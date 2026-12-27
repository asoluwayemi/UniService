package com.uniservice.cooperative.entity;

import com.uniservice.core.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** A staff cooperative society and its rules: minimum monthly savings, entrance fee and loan terms. */
@Entity
@Table(name = "cooperative_societies")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CooperativeSociety extends BaseEntity {
    @Column(nullable = false, length = 150) private String name;
    @Column(name = "registration_number", length = 60) private String registrationNumber;
    @Column(name = "monthly_minimum", nullable = false, precision = 14, scale = 2) private BigDecimal monthlyMinimum;
    @Column(name = "entrance_fee", nullable = false, precision = 14, scale = 2) @Builder.Default private BigDecimal entranceFee = BigDecimal.ZERO;
    /** A member may borrow up to this many times their savings balance. */
    @Column(name = "loan_multiple", nullable = false, precision = 5, scale = 2) @Builder.Default private BigDecimal loanMultiple = BigDecimal.valueOf(2);
    @Column(name = "max_loan_months", nullable = false) @Builder.Default private int maxLoanMonths = 24;
    /** Flat interest on the amount borrowed, as a percentage. */
    @Column(name = "loan_interest_rate", nullable = false, precision = 5, scale = 2) @Builder.Default private BigDecimal loanInterestRate = BigDecimal.ZERO;
    @Column(name = "guarantors_required", nullable = false) @Builder.Default private int guarantorsRequired = 2;
    @Column(nullable = false) @Builder.Default private boolean active = true;
}
