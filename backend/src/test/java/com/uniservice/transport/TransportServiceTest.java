package com.uniservice.transport;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.*;
import com.uniservice.transport.repository.*;
import com.uniservice.transport.service.FleetService;
import com.uniservice.transport.service.TransportService;
import com.uniservice.travel.entity.TravelRequest;
import com.uniservice.travel.entity.TravelStatus;
import com.uniservice.travel.repository.TravelRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransportServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final LocalDateTime MON_8 = LocalDateTime.of(2026, 12, 28, 8, 0);

    @Mock private TransportRequestRepository requests;
    @Mock private VehicleRepository vehicles;
    @Mock private DriverRepository drivers;
    @Mock private FuelPurchaseRepository fuel;
    @Mock private StaffProfileRepository staffProfiles;
    @Mock private TravelRequestRepository travelRequests;
    @Mock private UserRepository users;
    @Mock private FileStorageService storage;
    @Mock private NotificationService notifications;
    @Mock private FleetService fleet;

    private TransportService service;
    private User adaUser, head, officer, driverUser, stranger;
    private StaffProfile ada;
    private Vehicle bus, car;
    private Driver musa, tunde;

    @BeforeEach
    void setUp() {
        service = new TransportService(requests, vehicles, drivers, fuel, staffProfiles, travelRequests, users, storage,
                notifications, fleet, Clock.fixed(TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        adaUser = user(5L, "Ada", "Obi");
        head = user(6L, "Bayo", "Ade");
        officer = user(9L, "Tolu", "Officer");
        driverUser = user(12L, "Musa", "Driver");
        stranger = user(13L, "Other", "Head");
        OrgUnit faculty = OrgUnit.builder().name("Faculty of Science").head(user(1L, "Dean", "One")).build();
        faculty.setId(100L);
        OrgUnit dept = OrgUnit.builder().name("Physics").head(head).parent(faculty).build();
        dept.setId(101L);
        ada = StaffProfile.builder().user(adaUser).staffNumber("UI/1234").orgUnit(dept).build();
        ada.setId(10L);
        bus = vehicle(30L, "ABC 123 XY", 18);
        car = vehicle(31L, "KJA 9 AA", 4);
        musa = driver(40L, driverUser, "UI/D1");
        tunde = driver(41L, user(14L, "Tunde", "Driver"), "UI/D2");
        lenient().when(staffProfiles.findByUser(adaUser)).thenReturn(Optional.of(ada));
        lenient().when(requests.save(any())).thenAnswer(inv -> {
            TransportRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(70L);
            return r;
        });
        lenient().when(users.findByRoles_NameAndEnabledTrue("TRANSPORT_OFFICER")).thenReturn(List.of(officer));
        lenient().when(vehicles.findById(30L)).thenReturn(Optional.of(bus));
        lenient().when(vehicles.findById(31L)).thenReturn(Optional.of(car));
        lenient().when(drivers.findById(40L)).thenReturn(Optional.of(musa));
        lenient().when(drivers.findById(41L)).thenReturn(Optional.of(tunde));
        lenient().when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), any(), any())).thenReturn(List.of());
    }

    // ---- sending and the approval order ----

    @Test
    void newRequestGoesToTheHeadOfUnitFirst() {
        TransportResponse r = service.create(adaUser, input(MON_8, MON_8.plusHours(10), 6, null));

        assertThat(r.status()).isEqualTo(TransportStatus.PENDING_HEAD);
        assertThat(r.headApproverName()).isEqualTo("Bayo Ade");
        verify(notifications).notify(eq(head), contains("Ada Obi has asked for transport"), eq("/transport/approvals"));
        verify(notifications, never()).notify(eq(officer), anyString(), anyString());
    }

    @Test
    void theOfficerCannotAssignBeforeTheHeadHasApproved() {
        TransportRequest r = pending(TransportStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("head of unit has not reviewed");
    }

    @Test
    void headApprovalPassesTheRequestToTheTransportOfficer() {
        TransportRequest r = pending(TransportStatus.PENDING_HEAD);

        TransportResponse out = service.headDecide(r.getId(), new Decision(true, null), head);

        assertThat(out.status()).isEqualTo(TransportStatus.PENDING_OFFICER);
        assertThat(out.headDecidedBy()).isEqualTo("Bayo Ade");
        verify(notifications).notify(eq(officer), contains("needs a vehicle and driver"), eq("/transport/manage"));
        verify(notifications).notify(eq(adaUser), contains("approved your transport request"), eq("/my-transport"));
    }

    @Test
    void onlyTheHeadOfTheRequestersUnitCanApprove() {
        TransportRequest r = pending(TransportStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(true, null), stranger))
                .isInstanceOf(AccessDeniedException.class).hasMessageContaining("head of unit");
        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(true, null), adaUser))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(r.getStatus()).isEqualTo(TransportStatus.PENDING_HEAD);
    }

    @Test
    void theHeadMustGiveAReasonToRefuse() {
        TransportRequest r = pending(TransportStatus.PENDING_HEAD);

        assertThatThrownBy(() -> service.headDecide(r.getId(), new Decision(false, " "), head))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("reason");
        TransportResponse out = service.headDecide(r.getId(), new Decision(false, "Use the shuttle"), head);
        assertThat(out.status()).isEqualTo(TransportStatus.REJECTED);
    }

    @Test
    void whenTheRequesterHeadsTheirOwnUnitTheHeadAboveApproves() {
        ada.getOrgUnit().setHead(adaUser);

        TransportResponse r = service.create(adaUser, input(MON_8, MON_8.plusHours(10), 6, null));

        assertThat(r.headApproverName()).isEqualTo("Dean One");
    }

    @Test
    void aRequestForAnApprovedTripSkipsTheHeadWhoApprovedItAlready() {
        TravelRequest trip = TravelRequest.builder().staffProfile(ada).destination("Abuja").status(TravelStatus.APPROVED)
                .departureDate(MON_8.toLocalDate()).returnDate(MON_8.toLocalDate().plusDays(3)).build();
        trip.setId(55L);
        when(travelRequests.findById(55L)).thenReturn(Optional.of(trip));

        TransportResponse r = service.create(adaUser, input(MON_8, MON_8.plusDays(3), 2, 55L));

        assertThat(r.status()).isEqualTo(TransportStatus.PENDING_OFFICER);
        assertThat(r.travelRequestId()).isEqualTo(55L);
        assertThat(r.headApproverName()).isNull();
        verify(notifications, never()).notify(eq(head), anyString(), anyString());
        verify(notifications).notify(eq(officer), contains("approved travel request #55"), eq("/transport/manage"));
    }

    @Test
    void onlyAnApprovedTravelRequestOfYourOwnCanBeLinked() {
        TravelRequest trip = TravelRequest.builder().staffProfile(ada).destination("Abuja").status(TravelStatus.PENDING_HR)
                .departureDate(MON_8.toLocalDate()).returnDate(MON_8.toLocalDate().plusDays(3)).build();
        trip.setId(55L);
        when(travelRequests.findById(55L)).thenReturn(Optional.of(trip));

        assertThatThrownBy(() -> service.create(adaUser, input(MON_8, MON_8.plusDays(1), 2, 55L)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("approved");
    }

    @Test
    void theTimeBackMustBeAfterTheTimeOutAndNotInThePast() {
        assertThatThrownBy(() -> service.create(adaUser, input(MON_8, MON_8, 1, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(adaUser, input(TODAY.minusDays(1).atTime(8, 0), TODAY.atTime(18, 0), 1, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("past");
    }

    // ---- assignment ----

    @Test
    void assigningBooksTheVehicleAndDriverAndTellsBoth() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);

        TransportResponse out = service.assign(r.getId(), new AssignInput(30L, 40L, null), officer);

        assertThat(out.status()).isEqualTo(TransportStatus.ASSIGNED);
        assertThat(out.vehiclePlate()).isEqualTo("ABC 123 XY");
        assertThat(out.driverName()).isEqualTo("Musa Driver");
        verify(notifications).notify(eq(adaUser), contains("is booked"), eq("/my-transport"));
        verify(notifications).notify(eq(driverUser), contains("You are driving"), eq("/my-trips"));
    }

    @Test
    void aVehicleCannotBeDoubleBookedForOverlappingTimes() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        TransportRequest other = booked(71L, bus, tunde, MON_8.plusHours(4), MON_8.plusHours(12));
        when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), eq(r.getReturnAt()), eq(r.getDepartAt()))).thenReturn(List.of(other));

        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("ABC 123 XY is already booked").hasMessageContaining("#71");
        assertThat(r.getStatus()).isEqualTo(TransportStatus.PENDING_OFFICER);
    }

    @Test
    void aDriverCannotBeDoubleBookedForOverlappingTimes() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        TransportRequest other = booked(71L, car, musa, MON_8.minusHours(2), MON_8.plusHours(1));
        when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), any(), any())).thenReturn(List.of(other));

        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Musa Driver is already driving");
    }

    @Test
    void aBookingThatEndsWhenTheTripStartsIsNoClash() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        TransportRequest earlier = booked(71L, bus, musa, MON_8.minusHours(3), MON_8);
        when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), any(), any())).thenReturn(List.of(earlier));

        assertThat(service.assign(r.getId(), new AssignInput(30L, 40L, null), officer).status()).isEqualTo(TransportStatus.ASSIGNED);
    }

    @Test
    void reassigningAnExistingBookingDoesNotClashWithItself() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        r.setStatus(TransportStatus.ASSIGNED);
        r.setVehicle(bus);
        r.setDriver(musa);
        when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), any(), any())).thenReturn(List.of(r));

        TransportResponse out = service.assign(r.getId(), new AssignInput(30L, 41L, null), officer);

        assertThat(out.driverName()).isEqualTo("Tunde Driver");
        verify(notifications).notify(eq(driverUser), contains("no longer driving"), eq("/my-trips"));
    }

    @Test
    void theVehicleMustHaveEnoughSeats() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);

        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(31L, 40L, null), officer))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("has 4 passenger seats; the trip needs 6");
    }

    @Test
    void vehiclesUnderRepairOrWithLapsedPapersAndDriversWithLapsedLicencesCannotBeAssigned() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        bus.setStatus(VehicleStatus.UNDER_REPAIR);
        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer)).hasMessageContaining("under repair");
        bus.setStatus(VehicleStatus.AVAILABLE);
        bus.setInsuranceExpiry(MON_8.toLocalDate().minusDays(1));
        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer)).hasMessageContaining("insurance runs out");
        bus.setInsuranceExpiry(null);
        musa.setLicenceExpiry(MON_8.toLocalDate().minusDays(1));
        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), officer)).hasMessageContaining("licence runs out");
    }

    @Test
    void suggestionsListFreeVehiclesWithEnoughSeatsSmallestFirstAndFreeDrivers() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);
        r.setPassengers(3);
        Vehicle coaster = vehicle(32L, "LAG 1 CC", 30);
        Vehicle taken = vehicle(33L, "LAG 2 DD", 14);
        Vehicle repair = vehicle(34L, "LAG 3 EE", 14);
        repair.setStatus(VehicleStatus.UNDER_REPAIR);
        when(vehicles.findAllByOrderByPlateNumberAsc()).thenReturn(List.of(bus, car, coaster, taken, repair));
        when(drivers.findAllByOrderByIdAsc()).thenReturn(List.of(musa, tunde));
        when(requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(any(), any(), any()))
                .thenReturn(List.of(booked(71L, taken, tunde, MON_8.plusHours(1), MON_8.plusHours(2))));

        Suggestions s = service.suggestions(r.getId());

        assertThat(s.vehicles()).extracting(VehicleOption::plateNumber).containsExactly("KJA 9 AA", "ABC 123 XY", "LAG 1 CC");
        assertThat(s.drivers()).extracting(DriverOption::name).containsExactly("Musa Driver");
    }

    @Test
    void theOfficerCannotAssignTheirOwnRequest() {
        TransportRequest r = pending(TransportStatus.PENDING_OFFICER);

        assertThatThrownBy(() -> service.assign(r.getId(), new AssignInput(30L, 40L, null), adaUser)).isInstanceOf(AccessDeniedException.class);
    }

    // ---- trip log ----

    @Test
    void theDriverLogsTheTripAndTheDistanceIsWorkedOut() {
        TransportRequest r = assigned();
        bus.setOdometerKm(45_000);
        LocalDateTime out = TODAY.atTime(7, 30);

        TransportResponse started = service.startTrip(r.getId(), new StartTripInput(45_010, out), driverUser, false);
        assertThat(started.status()).isEqualTo(TransportStatus.IN_PROGRESS);
        assertThat(bus.getStatus()).isEqualTo(VehicleStatus.IN_USE);

        when(requests.findByVehicleAndStatusOrderByDepartAtDesc(bus, TransportStatus.IN_PROGRESS)).thenReturn(List.of(r));
        TransportResponse done = service.finishTrip(r.getId(), new FinishTripInput(45_262, TODAY.atTime(8, 55), "Smooth"), driverUser, false);

        assertThat(done.status()).isEqualTo(TransportStatus.COMPLETED);
        assertThat(done.distanceKm()).isEqualTo(252);
        assertThat(bus.getOdometerKm()).isEqualTo(45_262);
        assertThat(bus.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    }

    @Test
    void odometerReadingsMustNotGoBackwards() {
        TransportRequest r = assigned();
        bus.setOdometerKm(45_000);

        assertThatThrownBy(() -> service.startTrip(r.getId(), new StartTripInput(44_000, TODAY.atTime(7, 0)), driverUser, false))
                .hasMessageContaining("less than the last reading");
        service.startTrip(r.getId(), new StartTripInput(45_000, TODAY.atTime(7, 0)), driverUser, false);
        assertThatThrownBy(() -> service.finishTrip(r.getId(), new FinishTripInput(44_999, TODAY.atTime(8, 0), null), driverUser, false))
                .hasMessageContaining("cannot be less than the odometer out");
    }

    @Test
    void onlyTheAssignedDriverOrTheOfficerCanLogTheTrip() {
        TransportRequest r = assigned();

        assertThatThrownBy(() -> service.startTrip(r.getId(), new StartTripInput(0, TODAY.atTime(7, 0)), stranger, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(service.startTrip(r.getId(), new StartTripInput(0, TODAY.atTime(7, 0)), officer, true).status())
                .isEqualTo(TransportStatus.IN_PROGRESS);
    }

    @Test
    void fuelIsRecordedAgainstTheTripAndItsVehicle() {
        TransportRequest r = assigned();
        r.setStatus(TransportStatus.IN_PROGRESS);
        ArgumentCaptor<FuelPurchase> saved = ArgumentCaptor.forClass(FuelPurchase.class);
        when(fuel.save(saved.capture())).thenAnswer(inv -> inv.getArgument(0));

        service.addFuel(r.getId(), null, new BigDecimal("40"), new BigDecimal("34000"), null, driverUser, false);

        assertThat(saved.getValue().getVehicle()).isSameAs(bus);
        assertThat(saved.getValue().getLitres()).isEqualByComparingTo("40.00");
        assertThat(saved.getValue().getBoughtOn()).isEqualTo(TODAY);
        assertThatThrownBy(() -> service.addFuel(r.getId(), null, BigDecimal.ZERO, BigDecimal.TEN, null, driverUser, false))
                .hasMessageContaining("litres");
    }

    // ---- waiting for you ----

    @Test
    void pendingActionsShowTheHeadQueueTheDriversTripsAndTheOfficersQueue() {
        StaffProfile musaProfile = musa.getStaffProfile();
        when(staffProfiles.findByUser(driverUser)).thenReturn(Optional.of(musaProfile));
        when(drivers.findByStaffProfile(musaProfile)).thenReturn(Optional.of(musa));
        TransportRequest soon = booked(71L, bus, musa, TODAY.plusDays(1).atTime(8, 0), TODAY.plusDays(1).atTime(17, 0));
        TransportRequest unlogged = booked(72L, bus, musa, TODAY.minusDays(2).atTime(8, 0), TODAY.minusDays(2).atTime(17, 0));
        when(requests.findByDriverOrderByDepartAtDesc(musa)).thenReturn(List.of(soon, unlogged));

        assertThat(service.pendingActions(driverUser, Set.of())).extracting(PendingAction::title)
                .containsExactly("Upcoming trip: Ibadan", "Complete the trip log: Ibadan");

        when(requests.countByStatusAndHeadApprover(TransportStatus.PENDING_HEAD, head)).thenReturn(2L);
        assertThat(service.pendingActions(head, Set.of())).extracting(PendingAction::title, PendingAction::count)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Transport requests to review", 2));

        when(requests.countByStatus(TransportStatus.PENDING_OFFICER)).thenReturn(3L);
        when(fleet.alerts()).thenReturn(List.of(new Alert("INSURANCE", "ABC 123 XY", "Insurance expires", TODAY, false)));
        assertThat(service.pendingActions(officer, Set.of("TRANSPORT_MANAGE"))).extracting(PendingAction::link)
                .containsExactly("/transport/manage", "/transport/manage");
    }

    // ---- helpers ----

    private TransportRequest pending(TransportStatus status) {
        TransportRequest r = TransportRequest.builder().staffProfile(ada).purpose("Field trip").pickup("Main gate")
                .destination("Ibadan").departAt(MON_8).returnAt(MON_8.plusHours(10)).passengers(6)
                .headApprover(head).status(status).build();
        r.setId(70L);
        when(requests.findById(70L)).thenReturn(Optional.of(r));
        return r;
    }

    private TransportRequest assigned() {
        TransportRequest r = pending(TransportStatus.ASSIGNED);
        r.setDepartAt(TODAY.atTime(7, 0));
        r.setReturnAt(TODAY.atTime(18, 0));
        r.setVehicle(bus);
        r.setDriver(musa);
        return r;
    }

    private static TransportRequest booked(Long id, Vehicle v, Driver d, LocalDateTime out, LocalDateTime back) {
        StaffProfile s = StaffProfile.builder().staffNumber("UI/9").build();
        s.setId(99L);
        TransportRequest r = TransportRequest.builder().staffProfile(s).purpose("x").pickup("Gate").destination("Ibadan")
                .departAt(out).returnAt(back).passengers(1).status(TransportStatus.ASSIGNED).vehicle(v).driver(d).build();
        r.setId(id);
        return r;
    }

    private static RequestInput input(LocalDateTime out, LocalDateTime back, int passengers, Long travelId) {
        return new RequestInput("Field trip", "Main gate", "Ibadan", out, back, passengers, travelId);
    }

    private static Vehicle vehicle(Long id, String plate, int seats) {
        Vehicle v = Vehicle.builder().plateNumber(plate).make("Toyota").model("Hiace").type(VehicleType.BUS).seats(seats).build();
        v.setId(id);
        return v;
    }

    private static Driver driver(Long id, User u, String staffNo) {
        StaffProfile s = StaffProfile.builder().user(u).staffNumber(staffNo).build();
        s.setId(id + 1000);
        Driver d = Driver.builder().staffProfile(s).licenceNumber("LIC" + id).licenceExpiry(LocalDate.of(2028, 1, 1)).build();
        d.setId(id);
        return d;
    }

    private static User user(Long id, String first, String last) {
        User u = new User();
        u.setId(id);
        u.setFirstName(first);
        u.setLastName(last);
        u.setUsername(first.toLowerCase());
        return u;
    }
}
