package com.uniservice.verification.service;

import com.uniservice.payroll.service.PayrollHold;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Tells payroll to leave out staff whose salary is held pending verification. */
@Component
@RequiredArgsConstructor
public class SalaryHoldPayrollCheck implements PayrollHold {

    private final VerificationService verification;

    @Override
    public Optional<String> holdReason(StaffProfile staff) {
        return verification.holdReason(staff);
    }
}
