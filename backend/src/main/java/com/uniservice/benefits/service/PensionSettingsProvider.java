package com.uniservice.benefits.service;

import com.uniservice.benefits.entity.PensionBasis;
import com.uniservice.benefits.entity.PensionSettings;
import com.uniservice.benefits.repository.PensionSettingsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** The single settings row (seeded by migration V35); falls back to the statutory defaults if it is missing. */
@Component
@RequiredArgsConstructor
public class PensionSettingsProvider {

    private final PensionSettingsRepository repository;

    public PensionSettings get() {
        return repository.findFirstByOrderByIdAsc().orElseGet(PensionSettingsProvider::defaults);
    }

    static PensionSettings defaults() {
        return PensionSettings.builder().employeeRate(new BigDecimal("8.00")).employerRate(new BigDecimal("10.00"))
                .basis(PensionBasis.BASIC_AND_ALLOWANCES).gratuityMonthsPerYear(new BigDecimal("1.00")).gratuityMinYears(5).build();
    }
}
