package com.uniservice.housing;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.housing.dto.HousingDtos.*;
import com.uniservice.housing.entity.*;
import com.uniservice.housing.repository.*;
import com.uniservice.housing.service.HousingService;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HousingServiceTest {

    @Mock private HousingUnitRepository units;
    @Mock private HousingApplicationRepository applications;
    @Mock private HousingAllocationRepository allocations;
    @Mock private MaintenanceRequestRepository maintenance;
    @Mock private RentChargeRepository rentCharges;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private UserRepository users;
    @Mock private NotificationService notifications;
    @Mock private FileStorageService storage;

    private HousingService service;
    private final LocalDate today = LocalDate.of(2027, 3, 15);
    private User officer;

    @BeforeEach
    void setUp() {
        service = new HousingService(units, applications, allocations, maintenance, rentCharges, staffProfiles, users,
                notifications, storage, Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC));
        officer = new User();
        officer.setUsername("housing");
        lenient().when(allocations.save(any(HousingAllocation.class))).thenAnswer(i -> {
            HousingAllocation a = i.getArgument(0);
            if (a.getId() == null) a.setId(500L);
            return a;
        });
        lenient().when(units.save(any(HousingUnit.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(applications.save(any(HousingApplication.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(maintenance.save(any(MaintenanceRequest.class))).thenAnswer(i -> i.getArgument(0));
    }

    private StaffProfile staff(long id, String name, Integer grade, LocalDate firstAppointment) {
        User u = new User();
        u.setId(id);
        u.setUsername(name.toLowerCase());
        u.setFirstName(name);
        u.setLastName("Test");
        StaffProfile p = StaffProfile.builder().user(u).staffNumber("S-" + id).gradeLevel(grade)
                .dateOfFirstAppointment(firstAppointment).dateOfHire(firstAppointment).build();
        p.setId(id);
        return p;
    }

    private HousingApplication application(long id, StaffProfile p, LocalDate appliedOn) {
        HousingApplication a = HousingApplication.builder().staffProfile(p).appliedOn(appliedOn).status(ApplicationStatus.WAITING).build();
        a.setId(id);
        lenient().when(applications.findById(id)).thenReturn(Optional.of(a));
        return a;
    }

    private HousingUnit unit(long id, Integer min, Integer max, UnitStatus status) {
        HousingUnit u = HousingUnit.builder().estate("Staff Quarters").block("A").unitNumber(String.valueOf(id))
                .unitType(UnitType.THREE_BEDROOM_FLAT).minGrade(min).maxGrade(max)
                .monthlyRent(new BigDecimal("25000.00")).status(status).build();
        u.setId(id);
        lenient().when(units.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    // ---- eligibility ----

    @Test
    void unitEligibilityFollowsItsGradeBounds() {
        HousingUnit u = unit(1, 8, 12, UnitStatus.VACANT);
        assertThat(u.eligible(7)).isFalse();
        assertThat(u.eligible(8)).isTrue();
        assertThat(u.eligible(12)).isTrue();
        assertThat(u.eligible(13)).isFalse();
        assertThat(u.eligible(null)).isFalse();
        assertThat(unit(2, null, null, UnitStatus.VACANT).eligible(null)).isTrue();
        assertThat(unit(3, 14, null, UnitStatus.VACANT).eligible(17)).isTrue();
    }

    @Test
    void allocationIsRefusedWhenTheApplicantsGradeIsOutsideTheUnitsRange() {
        unit(1, 13, 17, UnitStatus.VACANT);
        application(20, staff(10, "Ada", 9, LocalDate.of(2015, 1, 1)), today.minusMonths(4));

        assertThatThrownBy(() -> service.allocate(new AllocateRequest(1L, 20L, today, null), officer))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("grade level 9").hasMessageContaining("grade levels 13 to 17");
        verify(allocations, never()).save(any());
    }

    @Test
    void allocatingAVacantUnitRecordsOccupationClosesTheApplicationAndNotifies() {
        HousingUnit u = unit(1, 8, 12, UnitStatus.VACANT);
        StaffProfile ada = staff(10, "Ada", 10, LocalDate.of(2015, 1, 1));
        HousingApplication app = application(20, ada, today.minusMonths(4));

        AllocationResponse res = service.allocate(new AllocateRequest(1L, 20L, today, "Two keys, fridge, 3 ceiling fans"), officer);

        assertThat(res.staffProfileId()).isEqualTo(10L);
        assertThat(res.occupiedOn()).isEqualTo(today);
        assertThat(res.inventoryNote()).isEqualTo("Two keys, fridge, 3 ceiling fans");
        assertThat(u.getStatus()).isEqualTo(UnitStatus.ALLOCATED);
        assertThat(app.getStatus()).isEqualTo(ApplicationStatus.ALLOCATED);
        verify(notifications).notify(eq(ada.getUser()), contains("Unit 1, Block A, Staff Quarters"), eq("/my-housing"));
    }

    // ---- one occupant per unit ----

    @Test
    void anOccupiedUnitCannotBeAllocatedAgain() {
        unit(1, null, null, UnitStatus.ALLOCATED);
        application(20, staff(10, "Ada", 10, null), today);

        assertThatThrownBy(() -> service.allocate(new AllocateRequest(1L, 20L, today, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Only a vacant unit");
    }

    @Test
    void aUnitWithAnOpenAllocationIsTreatedAsOccupiedEvenIfMarkedVacant() {
        HousingUnit u = unit(1, null, null, UnitStatus.VACANT);
        application(20, staff(10, "Ada", 10, null), today);
        when(allocations.findFirstByUnitAndVacatedOnIsNull(u)).thenReturn(Optional.of(new HousingAllocation()));

        assertThatThrownBy(() -> service.allocate(new AllocateRequest(1L, 20L, today, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Only a vacant unit");
    }

    @Test
    void aStaffMemberCannotOccupyTwoUnits() {
        unit(1, null, null, UnitStatus.VACANT);
        StaffProfile ada = staff(10, "Ada", 10, null);
        application(20, ada, today);
        when(allocations.findFirstByStaffProfileAndVacatedOnIsNull(ada)).thenReturn(Optional.of(new HousingAllocation()));

        assertThatThrownBy(() -> service.allocate(new AllocateRequest(1L, 20L, today, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already occupies");
    }

    @Test
    void anAllocatedUnitsStatusCannotBeEditedAway() {
        unit(1, null, null, UnitStatus.ALLOCATED);
        UnitRequest req = new UnitRequest("Staff Quarters", "A", "1", UnitType.DUPLEX, null, null,
                new BigDecimal("1000"), UnitStatus.VACANT, null);
        assertThatThrownBy(() -> service.updateUnit(1L, req, officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("vacating first");
    }

    @Test
    void vacatingFreesTheUnitAndRecordsConditionAndDamages() {
        HousingUnit u = unit(1, null, null, UnitStatus.ALLOCATED);
        StaffProfile ada = staff(10, "Ada", 10, null);
        HousingAllocation a = HousingAllocation.builder().unit(u).staffProfile(ada).occupiedOn(today.minusYears(2)).allocatedBy("x").build();
        a.setId(500L);
        when(allocations.findById(500L)).thenReturn(Optional.of(a));

        AllocationResponse res = service.vacate(500L,
                new VacateRequest(today, "Broken kitchen door", new BigDecimal("12000"), UnitStatus.UNDER_REPAIR), officer);

        assertThat(res.vacatedOn()).isEqualTo(today);
        assertThat(res.damagesCharge()).isEqualByComparingTo("12000");
        assertThat(u.getStatus()).isEqualTo(UnitStatus.UNDER_REPAIR);
        assertThatThrownBy(() -> service.vacate(500L, new VacateRequest(today, "again", null, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already vacated");
    }

    // ---- waiting list ----

    @Test
    void waitingListIsOrderedByPointsThenByWhoAppliedFirst() {
        // Ada: grade 12 (120) + 10 years (20) + 2 months (2) = 142
        HousingApplication ada = application(1, staff(10, "Ada", 12, LocalDate.of(2017, 1, 1)), today.minusMonths(2));
        // Bayo: grade 10 (100) + 20 years (40) + 6 months (6) = 146
        HousingApplication bayo = application(2, staff(11, "Bayo", 10, LocalDate.of(2007, 3, 1)), today.minusMonths(6));
        // Chi and Dupe tie on 142; Dupe applied earlier, so goes first
        HousingApplication chi = application(3, staff(12, "Chi", 12, LocalDate.of(2017, 1, 1)), today.minusMonths(2));
        HousingApplication dupe = application(4, staff(13, "Dupe", 12, LocalDate.of(2017, 1, 1)), today.minusMonths(2).minusDays(10));
        when(applications.findByStatus(ApplicationStatus.WAITING)).thenReturn(List.of(ada, bayo, chi, dupe));

        WaitingList list = service.waitingList();

        assertThat(list.entries()).extracting(WaitingEntry::staffName)
                .containsExactly("Bayo Test", "Dupe Test", "Ada Test", "Chi Test");
        WaitingEntry first = list.entries().get(0);
        assertThat(first.position()).isEqualTo(1);
        assertThat(first.gradePoints()).isEqualTo(100);
        assertThat(first.servicePoints()).isEqualTo(40);
        assertThat(first.waitingPoints()).isEqualTo(6);
        assertThat(first.points()).isEqualTo(146);
        assertThat(list.pointsRule()).contains("10 per grade level");
    }

    @Test
    void staffCannotJoinTheListTwiceOrWhileOccupyingQuarters() {
        User u = new User();
        StaffProfile ada = staff(10, "Ada", 10, null);
        when(staffProfiles.findByUser(u)).thenReturn(Optional.of(ada));
        when(applications.findFirstByStaffProfileAndStatus(ada, ApplicationStatus.WAITING))
                .thenReturn(Optional.of(new HousingApplication()));
        assertThatThrownBy(() -> service.apply(new ApplicationRequest(null, null, null), u))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already on the housing waiting list");

        when(applications.findFirstByStaffProfileAndStatus(ada, ApplicationStatus.WAITING)).thenReturn(Optional.empty());
        when(allocations.findFirstByStaffProfileAndVacatedOnIsNull(ada)).thenReturn(Optional.of(new HousingAllocation()));
        assertThatThrownBy(() -> service.apply(new ApplicationRequest(null, null, null), u))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("already occupy");
    }

    // ---- maintenance ----

    @Test
    void schedulingARepairNotifiesTheOccupant() {
        HousingUnit u = unit(1, null, null, UnitStatus.ALLOCATED);
        StaffProfile ada = staff(10, "Ada", 10, null);
        HousingAllocation a = HousingAllocation.builder().unit(u).staffProfile(ada).occupiedOn(today).allocatedBy("x").build();
        MaintenanceRequest r = MaintenanceRequest.builder().allocation(a).category(MaintenanceCategory.PLUMBING)
                .description("Leaking tap").urgency(MaintenanceUrgency.NORMAL).status(MaintenanceStatus.REPORTED).build();
        r.setId(70L);
        when(maintenance.findById(70L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.updateMaintenance(70L, new MaintenanceUpdate(MaintenanceStatus.SCHEDULED, null, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("scheduled for");

        MaintenanceResponse res = service.updateMaintenance(70L,
                new MaintenanceUpdate(MaintenanceStatus.SCHEDULED, today.plusDays(2), "Plumber visiting"), officer);
        assertThat(res.status()).isEqualTo(MaintenanceStatus.SCHEDULED);
        verify(notifications).notify(eq(ada.getUser()), contains("scheduled for " + today.plusDays(2)), eq("/my-housing"));

        res = service.updateMaintenance(70L, new MaintenanceUpdate(MaintenanceStatus.DONE, null, null), officer);
        assertThat(res.completedOn()).isEqualTo(today);
        verify(notifications).notify(eq(ada.getUser()), contains("marked done"), eq("/my-housing"));
    }

    @Test
    void onlyOccupantsCanReportRepairs() {
        User u = new User();
        StaffProfile ada = staff(10, "Ada", 10, null);
        when(staffProfiles.findByUser(u)).thenReturn(Optional.of(ada));
        assertThatThrownBy(() -> service.report(new MaintenanceInput(MaintenanceCategory.ROOFING, "Leak", MaintenanceUrgency.HIGH), null, u))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("do not occupy");
    }

    @Test
    void housingOfficersSeeRepairsToSchedule() {
        when(maintenance.countByStatus(MaintenanceStatus.REPORTED)).thenReturn(3L);
        when(applications.countByStatus(ApplicationStatus.WAITING)).thenReturn(0L);
        assertThat(service.pendingActions(officer, Set.of("HOUSING_MANAGE")))
                .extracting(a -> a.title() + ":" + a.count()).containsExactly("Maintenance requests to schedule:3");
        assertThat(service.pendingActions(officer, Set.of())).isEmpty();
    }
}
