package com.uniservice.payroll.service;

/**
 * Published inside the finalizing transaction, so a listener that fails rolls the finalization back.
 * Other modules use it to act on their own payslip lines, such as recording loan repayments.
 */
public record PayrollRunFinalizedEvent(Long runId, String period, String finalizedBy) {}
