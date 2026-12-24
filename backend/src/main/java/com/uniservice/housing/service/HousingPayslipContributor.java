package com.uniservice.housing.service;

import com.uniservice.payroll.entity.ComponentType;
import com.uniservice.payroll.service.PayslipContributor;
import com.uniservice.staff.entity.StaffProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** Adds the monthly rent for university quarters to each occupant's payslip. */
@Component
@RequiredArgsConstructor
public class HousingPayslipContributor implements PayslipContributor {

    private final HousingRentService rent;

    @Override
    public Contribution contribute(StaffProfile staff, YearMonth period, BigDecimal basic, BigDecimal allowances) {
        return rent.rentLine(staff, period)
                .map(l -> new Contribution(List.of(new Line(l.name(), ComponentType.DEDUCTION, l.amount(), l.reference())),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
                .orElse(Contribution.none());
    }
}
