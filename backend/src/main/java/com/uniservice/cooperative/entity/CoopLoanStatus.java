package com.uniservice.cooperative.entity;

/** A loan waits for its guarantors, then for the cooperative officer; once approved it is repaid through payroll. */
public enum CoopLoanStatus { AWAITING_GUARANTORS, PENDING_APPROVAL, ACTIVE, COMPLETED, DECLINED, CANCELLED }
