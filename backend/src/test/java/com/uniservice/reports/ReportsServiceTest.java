package com.uniservice.reports;

import com.uniservice.auth.entity.User;
import com.uniservice.documents.repository.StaffDocumentRepository;
import com.uniservice.leave.entity.LeaveRequest;
import com.uniservice.leave.entity.LeaveStatus;
import com.uniservice.leave.repository.LeaveRequestRepository;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.reports.dto.HrSummaryResponse;
import com.uniservice.reports.service.ReportsService;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.EmploymentType;
import com.uniservice.staff.entity.StaffCategory;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.*;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportsServiceTest {

    @Mock private StaffProfileRepository staffProfiles;
    @Mock private LeaveRequestRepository leaves;
    @Mock private StaffDocumentRepository documents;

    private ReportsService service;
    private final LocalDate today = LocalDate.of(2027, 6, 15);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
        service = new ReportsService(staffProfiles, leaves, documents, clock);
    }

    private StaffProfile staff(long id, StaffCategory cat, EmploymentType type, EmploymentStatus status,
                               String unit, LocalDate hired, LocalDate contractEnd) {
        User u = new User();
        u.setFirstName("F" + id);
        u.setLastName("L" + id);
        OrgUnit ou = null;
        if (unit != null) {
            ou = new OrgUnit();
            ou.setName(unit);
        }
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("S-" + id).category(cat).employmentType(type)
                .employmentStatus(status).orgUnit(ou).dateOfHire(hired).contractEndDate(contractEnd).build();
        p.setId(id);
        return p;
    }

    @Test
    void summarisesHeadcountBreakdownsHiresAndExpiringContracts() {
        when(staffProfiles.findAll()).thenReturn(List.of(
                staff(1, StaffCategory.ACADEMIC, EmploymentType.FULL_TIME, EmploymentStatus.ACTIVE, "Physics", LocalDate.of(2027, 6, 1), null),
                staff(2, StaffCategory.ACADEMIC, EmploymentType.CONTRACT, EmploymentStatus.ON_LEAVE, "Physics", LocalDate.of(2027, 5, 10), today.plusDays(30)),
                staff(3, StaffCategory.NON_ACADEMIC, EmploymentType.CONTRACT, EmploymentStatus.ACTIVE, null, LocalDate.of(2020, 1, 1), today.plusDays(120)),
                staff(4, StaffCategory.NON_ACADEMIC, EmploymentType.FULL_TIME, EmploymentStatus.SEPARATED, "Registry", LocalDate.of(2027, 6, 2), today.plusDays(5))));
        when(leaves.findByStatusOrderByCreatedAtAsc(LeaveStatus.PENDING)).thenReturn(List.of(new LeaveRequest(), new LeaveRequest()));
        when(documents.findByExpiryDateLessThanEqualOrderByExpiryDateAsc(today.plusDays(60))).thenReturn(List.of());

        HrSummaryResponse r = service.summary();

        assertThat(r.headcount()).isEqualTo(3);                         // separated staff excluded
        assertThat(r.byCategory()).containsEntry("ACADEMIC", 2).containsEntry("NON_ACADEMIC", 1);
        assertThat(r.byEmploymentType()).containsEntry("CONTRACT", 2).containsEntry("FULL_TIME", 1);
        assertThat(r.byEmploymentStatus()).containsEntry("SEPARATED", 1).containsEntry("ACTIVE", 2);
        assertThat(r.byUnit()).extracting("unit").containsExactly("Physics", "Unassigned");
        assertThat(r.hiresByMonth()).hasSize(12).containsEntry("2027-06", 2).containsEntry("2027-05", 1).containsEntry("2026-07", 0);
        assertThat(r.contractsExpiring()).hasSize(1);                   // 30 days yes; 120 days no; separated no
        assertThat(r.contractsExpiring().get(0).staffNumber()).isEqualTo("S-2");
        assertThat(r.pendingLeaveRequests()).isEqualTo(2);
    }

    @Test
    void emptyInstitutionProducesZeroedSummary() {
        when(staffProfiles.findAll()).thenReturn(List.of());
        when(leaves.findByStatusOrderByCreatedAtAsc(LeaveStatus.PENDING)).thenReturn(List.of());
        when(documents.findByExpiryDateLessThanEqualOrderByExpiryDateAsc(today.plusDays(60))).thenReturn(List.of());

        HrSummaryResponse r = service.summary();

        assertThat(r.headcount()).isZero();
        assertThat(r.byUnit()).isEmpty();
        assertThat(r.hiresByMonth().values()).allMatch(v -> v == 0);
    }
}
