package com.uniservice.reports.service;

import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.reports.dto.HrSummaryResponse;
import com.uniservice.reports.dto.HrSummaryResponse.ContractExpiry;
import com.uniservice.reports.dto.HrSummaryResponse.UnitCount;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReportsService {
    static final int CONTRACT_WINDOW_DAYS = 90;
    static final int DOCUMENT_WINDOW_DAYS = 60;
    static final int MAX_UNITS = 15;

    private final StaffProfileRepository staffProfiles;
    private final LeaveRequestRepository leaves;
    private final StaffDocumentRepository documents;
    private final Clock clock;

    @Transactional(readOnly = true)
    public HrSummaryResponse summary() {
        LocalDate today = LocalDate.now(clock);
        List<StaffProfile> all = staffProfiles.findAll();
        List<StaffProfile> current = all.stream().filter(p -> p.getEmploymentStatus() != EmploymentStatus.SEPARATED).toList();

        Map<String, Integer> hires = new LinkedHashMap<>();
        YearMonth thisMonth = YearMonth.from(today);
        for (int i = 11; i >= 0; i--) hires.put(thisMonth.minusMonths(i).toString(), 0);
        for (StaffProfile p : all) {
            if (p.getDateOfHire() != null) hires.computeIfPresent(YearMonth.from(p.getDateOfHire()).toString(), (k, v) -> v + 1);
        }

        List<UnitCount> units = current.stream()
                .collect(Collectors.groupingBy(p -> p.getOrgUnit() == null ? "Unassigned" : p.getOrgUnit().getName(), Collectors.counting()))
                .entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX_UNITS).map(e -> new UnitCount(e.getKey(), e.getValue().intValue())).toList();

        LocalDate contractCutoff = today.plusDays(CONTRACT_WINDOW_DAYS);
        List<ContractExpiry> expiring = current.stream()
                .filter(p -> p.getContractEndDate() != null && !p.getContractEndDate().isBefore(today)
                        && !p.getContractEndDate().isAfter(contractCutoff))
                .sorted(Comparator.comparing(StaffProfile::getContractEndDate))
                .map(p -> new ContractExpiry(p.getId(), p.getUser().getFirstName() + " " + p.getUser().getLastName(),
                        p.getStaffNumber(), p.getContractEndDate())).toList();

        return new HrSummaryResponse(
                current.size(),
                count(current, p -> p.getCategory().name()),
                count(current, p -> p.getEmploymentType().name()),
                count(all, p -> p.getEmploymentStatus().name()),
                units, hires, expiring,
                leaves.findByStatusOrderByCreatedAtAsc(LeaveStatus.PENDING).size(),
                documents.findByExpiryDateLessThanEqualOrderByExpiryDateAsc(today.plusDays(DOCUMENT_WINDOW_DAYS)).size());
    }

    private static Map<String, Integer> count(List<StaffProfile> staff, Function<StaffProfile, String> key) {
        Map<String, Integer> out = new TreeMap<>();
        for (StaffProfile p : staff) out.merge(key.apply(p), 1, Integer::sum);
        return out;
    }
}
