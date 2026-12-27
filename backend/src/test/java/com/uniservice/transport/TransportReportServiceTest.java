package com.uniservice.transport;

import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.*;
import com.uniservice.transport.repository.FuelPurchaseRepository;
import com.uniservice.transport.repository.MaintenanceRecordRepository;
import com.uniservice.transport.repository.TransportRequestRepository;
import com.uniservice.transport.repository.VehicleRepository;
import com.uniservice.transport.service.TransportReportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransportReportServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    @Mock private TransportRequestRepository requests;
    @Mock private VehicleRepository vehicles;
    @Mock private FuelPurchaseRepository fuel;
    @Mock private MaintenanceRecordRepository maintenance;

    private TransportReportService service;
    private Vehicle bus, car, retired;
    private StaffProfile physics, chemistry;

    @BeforeEach
    void setUp() {
        service = new TransportReportService(requests, vehicles, fuel, maintenance,
                Clock.fixed(Instant.parse("2026-12-20T09:00:00Z"), ZoneOffset.UTC));
        bus = vehicle(30L, "ABC 123 XY", VehicleStatus.AVAILABLE);
        car = vehicle(31L, "KJA 9 AA", VehicleStatus.AVAILABLE);
        retired = vehicle(32L, "OLD 1", VehicleStatus.OUT_OF_SERVICE);
        physics = staff("Physics");
        chemistry = staff("Chemistry");
        when(vehicles.findAllByOrderByPlateNumberAsc()).thenReturn(List.of(bus, car, retired));
        when(requests.findByStatusInAndDepartAtGreaterThanEqualAndDepartAtLessThanOrderByDepartAtAsc(any(), any(), any())).thenReturn(List.of(
                trip(physics, bus, LocalDateTime.of(2026, 11, 3, 8, 0), 45_000, 45_250),
                trip(physics, bus, LocalDateTime.of(2026, 12, 3, 8, 0), 45_250, 45_400),
                trip(chemistry, bus, LocalDateTime.of(2026, 12, 9, 8, 0), null, null)));
        when(fuel.findByBoughtOnBetween(FROM, TO)).thenReturn(List.of(
                fuel(bus, "25.50", "21675.00"), fuel(bus, "14.50", "12325.00")));
        when(maintenance.findByDoneOnBetween(FROM, TO)).thenReturn(List.of(
                MaintenanceRecord.builder().vehicle(bus).doneOn(FROM).workDone("Service").cost(new BigDecimal("85000.00")).recordedBy("x").build()));
    }

    @Test
    void distanceAndFuelUseAreWorkedOutPerVehicle() {
        Report r = service.report(FROM, TO);

        VehicleUsage u = r.vehicles().get(0);
        assertThat(u.plateNumber()).isEqualTo("ABC 123 XY");
        assertThat(u.trips()).isEqualTo(3);
        assertThat(u.distanceKm()).isEqualTo(400);              // 250 + 150; the trip still on the road has no distance yet
        assertThat(u.litres()).isEqualByComparingTo("40.00");
        assertThat(u.fuelCost()).isEqualByComparingTo("34000.00");
        assertThat(u.kmPerLitre()).isEqualByComparingTo("10.00"); // 400 km / 40 l
        assertThat(u.costPerKm()).isEqualByComparingTo("85.00");  // ₦34,000 / 400 km
        assertThat(u.maintenanceCost()).isEqualByComparingTo("85000.00");

        VehicleUsage unused = r.vehicles().get(1);
        assertThat(unused.kmPerLitre()).isNull();
        assertThat(unused.costPerKm()).isNull();
    }

    @Test
    void tripsAreCountedPerUnitAndMonth() {
        assertThat(service.report(FROM, TO).units()).extracting(UnitMonth::unitName, UnitMonth::month, UnitMonth::trips).containsExactly(
                org.assertj.core.groups.Tuple.tuple("Physics", "2026-11", 1L),
                org.assertj.core.groups.Tuple.tuple("Chemistry", "2026-12", 1L),
                org.assertj.core.groups.Tuple.tuple("Physics", "2026-12", 1L));
    }

    @Test
    void idleVehiclesAreThoseInServiceWithNoTrips() {
        assertThat(service.report(FROM, TO).idle()).extracting(VehicleOption::plateNumber).containsExactly("KJA 9 AA");
    }

    @Test
    void theReportExportsAsCsv() {
        String csv = new String(service.csv("vehicles", FROM, TO), StandardCharsets.UTF_8);

        assertThat(csv.lines().findFirst()).hasValue("Plate number,Vehicle,Trips,Distance (km),Fuel (litres),Fuel cost,Km per litre,Fuel cost per km,Maintenance cost");
        assertThat(csv).contains("ABC 123 XY,ABC 123 XY · Toyota Hiace,3,400,40.00,34000.00,10.00,85.00,85000.00");
        assertThat(new String(service.csv("units", FROM, TO), StandardCharsets.UTF_8)).contains("Physics,2026-11,1");
    }

    private static TransportRequest trip(StaffProfile s, Vehicle v, LocalDateTime out, Integer odoOut, Integer odoIn) {
        return TransportRequest.builder().staffProfile(s).vehicle(v).departAt(out).returnAt(out.plusHours(8))
                .status(odoIn == null ? TransportStatus.ASSIGNED : TransportStatus.COMPLETED)
                .odometerOut(odoOut).odometerIn(odoIn).passengers(1).purpose("x").pickup("x").destination("x").build();
    }

    private static FuelPurchase fuel(Vehicle v, String litres, String amount) {
        return FuelPurchase.builder().vehicle(v).litres(new BigDecimal(litres)).amount(new BigDecimal(amount)).boughtOn(FROM).recordedBy("x").build();
    }

    private static StaffProfile staff(String unit) {
        OrgUnit u = OrgUnit.builder().name(unit).build();
        return StaffProfile.builder().staffNumber("UI/" + unit).orgUnit(u).build();
    }

    private static Vehicle vehicle(Long id, String plate, VehicleStatus status) {
        Vehicle v = Vehicle.builder().plateNumber(plate).make("Toyota").model("Hiace").type(VehicleType.BUS).seats(14).status(status).build();
        v.setId(id);
        return v;
    }
}
