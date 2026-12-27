package com.uniservice.transport;

import com.uniservice.auth.entity.User;
import com.uniservice.property.entity.PropertyCategory;
import com.uniservice.property.entity.PropertyItem;
import com.uniservice.property.repository.PropertyItemRepository;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.*;
import com.uniservice.transport.repository.DriverRepository;
import com.uniservice.transport.repository.MaintenanceRecordRepository;
import com.uniservice.transport.repository.VehicleRepository;
import com.uniservice.transport.service.FleetService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FleetServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Mock private VehicleRepository vehicles;
    @Mock private DriverRepository drivers;
    @Mock private MaintenanceRecordRepository maintenance;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private PropertyItemRepository propertyItems;

    private FleetService service;

    @BeforeEach
    void setUp() {
        service = new FleetService(vehicles, drivers, maintenance, staffProfiles, propertyItems,
                Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        lenient().when(vehicles.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(maintenance.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void papersAreFlaggedThirtyDaysBeforeTheyRunOutAndAsOverdueAfter() {
        Vehicle v = vehicle();
        v.setInsuranceExpiry(TODAY.plusDays(30));
        v.setRoadworthinessExpiry(TODAY.minusDays(1));
        when(vehicles.findAllByOrderByPlateNumberAsc()).thenReturn(List.of(v));

        List<Alert> alerts = service.alerts();

        assertThat(alerts).extracting(Alert::kind, Alert::overdue).containsExactly(
                org.assertj.core.groups.Tuple.tuple("ROADWORTHINESS", true),
                org.assertj.core.groups.Tuple.tuple("INSURANCE", false));
        assertThat(alerts.get(1).message()).isEqualTo("Insurance expires on " + TODAY.plusDays(30));

        v.setInsuranceExpiry(TODAY.plusDays(31));
        v.setRoadworthinessExpiry(null);
        assertThat(service.alerts()).isEmpty();
    }

    @Test
    void aDriversLicenceIsFlaggedBeforeItRunsOutButNotForInactiveDrivers() {
        StaffProfile s = StaffProfile.builder().staffNumber("UI/D1").build();
        Driver d = Driver.builder().staffProfile(s).licenceNumber("L1").licenceExpiry(TODAY.plusDays(10)).build();
        Driver retired = Driver.builder().staffProfile(s).licenceNumber("L2").licenceExpiry(TODAY.minusDays(10)).active(false).build();
        when(drivers.findAllByOrderByIdAsc()).thenReturn(List.of(d, retired));

        assertThat(service.alerts()).extracting(Alert::kind, Alert::subject, Alert::overdue)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("LICENCE", "UI/D1", false));
    }

    @Test
    void aServiceIsDueWithinFiveHundredKmOfTheInterval() {
        Vehicle v = vehicle();
        v.setServiceIntervalKm(5000);
        v.setLastServiceOdometerKm(40_000);
        v.setLastServiceDate(TODAY.minusMonths(1));
        v.setOdometerKm(44_499);
        when(vehicles.findAllByOrderByPlateNumberAsc()).thenReturn(List.of(v));
        assertThat(service.alerts()).isEmpty();

        v.setOdometerKm(44_500);
        assertThat(service.alerts()).singleElement().satisfies(a -> {
            assertThat(a.kind()).isEqualTo("SERVICE");
            assertThat(a.overdue()).isFalse();
            assertThat(a.message()).contains("at 45000 km");
        });

        v.setOdometerKm(45_000);
        assertThat(service.alerts()).singleElement().satisfies(a -> assertThat(a.overdue()).isTrue());
    }

    @Test
    void aServiceIsDueByMonthsWhicheverComesFirst() {
        Vehicle v = vehicle();
        v.setServiceIntervalKm(10_000);
        v.setServiceIntervalMonths(6);
        v.setLastServiceOdometerKm(40_000);
        v.setOdometerKm(41_000);
        v.setLastServiceDate(LocalDate.of(2026, 7, 10));
        when(vehicles.findAllByOrderByPlateNumberAsc()).thenReturn(List.of(v));

        Alert soon = service.alerts().get(0);
        assertThat(soon.overdue()).isFalse();
        assertThat(soon.dueDate()).isEqualTo(LocalDate.of(2027, 1, 10));

        v.setLastServiceDate(TODAY.minusMonths(7));
        assertThat(service.alerts().get(0).overdue()).isTrue();
    }

    @Test
    void loggingAServiceRestartsTheReminderAndMovesTheOdometerOn() {
        Vehicle v = vehicle();
        v.setId(30L);
        v.setServiceIntervalKm(5000);
        v.setLastServiceOdometerKm(40_000);
        v.setLastServiceDate(TODAY.minusMonths(4));
        v.setOdometerKm(45_200);
        when(vehicles.findById(30L)).thenReturn(Optional.of(v));

        service.addMaintenance(30L, new MaintenanceInput(TODAY, "Oil and filters", new BigDecimal("85000"), 45_250, true), user());

        assertThat(v.getLastServiceOdometerKm()).isEqualTo(45_250);
        assertThat(v.getLastServiceDate()).isEqualTo(TODAY);
        assertThat(v.getOdometerKm()).isEqualTo(45_250);
        assertThat(FleetService.EXPIRY_WARNING_DAYS).isEqualTo(30);
        assertThat(service.alerts()).isEmpty();
    }

    @Test
    void repairsThatAreNotAServiceLeaveTheReminderAlone() {
        Vehicle v = vehicle();
        v.setId(30L);
        v.setLastServiceOdometerKm(40_000);
        v.setLastServiceDate(TODAY.minusMonths(4));
        when(vehicles.findById(30L)).thenReturn(Optional.of(v));

        service.addMaintenance(30L, new MaintenanceInput(TODAY, "New tyre", new BigDecimal("60000"), null, false), user());

        assertThat(v.getLastServiceOdometerKm()).isEqualTo(40_000);
        assertThatThrownBy(() -> service.addMaintenance(30L, new MaintenanceInput(TODAY, "Service", BigDecimal.ONE, null, true), user()))
                .hasMessageContaining("odometer");
    }

    @Test
    void aVehicleCanBeLinkedToItsEntryOnThePropertyRegisterOnce() {
        PropertyItem item = PropertyItem.builder().tagNumber("UI-VEH-001").name("Toyota Hiace").category(PropertyCategory.VEHICLE).build();
        item.setId(5L);
        when(propertyItems.findById(5L)).thenReturn(Optional.of(item));

        VehicleResponse r = service.createVehicle(input("abc  123 xy", 5L));
        assertThat(r.plateNumber()).isEqualTo("ABC 123 XY");
        assertThat(r.propertyTagNumber()).isEqualTo("UI-VEH-001");

        when(vehicles.existsByPropertyItemId(5L)).thenReturn(true);
        assertThatThrownBy(() -> service.createVehicle(input("XYZ 1", 5L))).hasMessageContaining("already linked");

        item.setCategory(PropertyCategory.LAPTOP);
        assertThatThrownBy(() -> service.createVehicle(input("XYZ 2", 5L))).hasMessageContaining("not a vehicle");
    }

    @Test
    void plateNumbersAreUnique() {
        when(vehicles.existsByPlateNumberIgnoreCase("ABC 123 XY")).thenReturn(true);

        assertThatThrownBy(() -> service.createVehicle(input("ABC 123 XY", null))).hasMessageContaining("already in the fleet");
    }

    private static VehicleInput input(String plate, Long propertyId) {
        return new VehicleInput(plate, "Toyota", "Hiace", VehicleType.BUS, 14, VehicleStatus.AVAILABLE, propertyId,
                null, null, 1000, null, null, null, null, null);
    }

    private static Vehicle vehicle() {
        return Vehicle.builder().plateNumber("ABC 123 XY").make("Toyota").model("Hiace").type(VehicleType.BUS).seats(14).build();
    }

    private static User user() {
        User u = new User();
        u.setId(9L);
        u.setFirstName("Tolu");
        u.setLastName("Officer");
        return u;
    }
}
