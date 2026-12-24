package com.uniservice.payroll.service;

import com.uniservice.staff.entity.StaffProfile;

import java.util.Optional;

/**
 * Says whether a staff member's salary must be held, so payroll leaves them out of a run. Implementations live
 * outside the payroll package (verification exercises, for example), so payroll does not depend on them.
 */
public interface PayrollHold {

    /** Why this person's pay is held, or empty when it is not. */
    Optional<String> holdReason(StaffProfile staff);
}
