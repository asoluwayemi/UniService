package com.uniservice.loans.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Lending rules, under {@code app.loans}. Amounts are multiples of the staff member's monthly basic pay. */
@Component
@ConfigurationProperties(prefix = "app.loans")
@Getter @Setter
public class LoanProperties {
    /** All loan repayments and standing deductions together may take at most this share of monthly basic pay. */
    private BigDecimal maxRepaymentPercent = new BigDecimal("33.33");
    /** A salary advance may be at most this many months of basic pay. */
    private BigDecimal advanceMaxBasicMultiple = BigDecimal.ONE;
    /** ... repaid over at most this many months. */
    private int advanceMaxMonths = 3;
    /** Other loans may be at most this many months of basic pay. */
    private BigDecimal loanMaxBasicMultiple = new BigDecimal("12");
    private int loanMaxMonths = 60;
    private BigDecimal maxInterestRate = new BigDecimal("30");
}
