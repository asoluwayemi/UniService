package com.uniservice.reports.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record HrSummaryResponse(
        int headcount,
        Map<String, Integer> byCategory,
        Map<String, Integer> byEmploymentType,
        Map<String, Integer> byEmploymentStatus,
        List<UnitCount> byUnit,
        Map<String, Integer> hiresByMonth,
        List<ContractExpiry> contractsExpiring,
        int pendingLeaveRequests,
        int documentsExpiringSoon) {

    public record UnitCount(String unit, int count) {}

    public record ContractExpiry(Long staffProfileId, String staffName, String staffNumber, LocalDate contractEndDate) {}
}
