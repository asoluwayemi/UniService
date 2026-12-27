package com.uniservice.transport.service;

import com.uniservice.auth.entity.User;
import com.uniservice.property.entity.PropertyCategory;
import com.uniservice.property.entity.PropertyItem;
import com.uniservice.property.repository.PropertyItemRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.Driver;
import com.uniservice.transport.entity.MaintenanceRecord;
import com.uniservice.transport.entity.Vehicle;
import com.uniservice.transport.repository.DriverRepository;
import com.uniservice.transport.repository.MaintenanceRecordRepository;
import com.uniservice.transport.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;

import static com.uniservice.transport.service.TransportNames.*;

/**
 * The fleet the transport officer keeps: vehicles (optionally the same vehicle as an entry on the property register),
 * drivers and each vehicle's maintenance log. Insurance, road-worthiness and licences are flagged
 * {@value #EXPIRY_WARNING_DAYS} days before they run out; a service is flagged {@value #SERVICE_WARNING_KM} km or
 * {@value #EXPIRY_WARNING_DAYS} days before it falls due.
 */
@Service
@RequiredArgsConstructor
public class FleetService {

    public static final int EXPIRY_WARNING_DAYS = 30;
    public static final int SERVICE_WARNING_KM = 500;

    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final MaintenanceRecordRepository maintenance;
    private final StaffProfileRepository staffProfiles;
    private final PropertyItemRepository propertyItems;
    private final Clock clock;

    // ---- vehicles ----

    @Transactional(readOnly = true)
    public List<VehicleResponse> vehicles() {
        LocalDate today = today();
        return vehicles.findAllByOrderByPlateNumberAsc().stream().map(v -> toResponse(v, today)).toList();
    }

    @Transactional
    public VehicleResponse createVehicle(VehicleInput in) {
        String plate = plate(in.plateNumber());
        if (vehicles.existsByPlateNumberIgnoreCase(plate)) throw new IllegalArgumentException("A vehicle with plate number " + plate + " is already in the fleet");
        Vehicle v = new Vehicle();
        apply(v, in, plate);
        return toResponse(vehicles.save(v), today());
    }

    @Transactional
    public VehicleResponse updateVehicle(Long id, VehicleInput in) {
        Vehicle v = vehicle(id);
        String plate = plate(in.plateNumber());
        if (vehicles.existsByPlateNumberIgnoreCaseAndIdNot(plate, id)) throw new IllegalArgumentException("A vehicle with plate number " + plate + " is already in the fleet");
        apply(v, in, plate);
        return toResponse(v, today());
    }

    private void apply(Vehicle v, VehicleInput in, String plate) {
        PropertyItem item = null;
        if (in.propertyItemId() != null) {
            item = propertyItems.findById(in.propertyItemId()).orElseThrow(() -> new NoSuchElementException("Property item not found"));
            if (item.getCategory() != PropertyCategory.VEHICLE) throw new IllegalArgumentException(item.getTagNumber() + " is not a vehicle on the property register");
            boolean taken = v.getId() == null ? vehicles.existsByPropertyItemId(item.getId()) : vehicles.existsByPropertyItemIdAndIdNot(item.getId(), v.getId());
            if (taken) throw new IllegalArgumentException(item.getTagNumber() + " is already linked to another fleet vehicle");
        }
        if ((in.lastServiceOdometerKm() != null) && in.lastServiceOdometerKm() > in.odometerKm()) {
            throw new IllegalArgumentException("The last service cannot be at more kilometres than the odometer reads now");
        }
        v.setPlateNumber(plate);
        v.setMake(in.make().trim());
        v.setModel(in.model().trim());
        v.setType(in.type());
        v.setSeats(in.seats());
        v.setStatus(in.status());
        v.setPropertyItem(item);
        v.setInsuranceExpiry(in.insuranceExpiry());
        v.setRoadworthinessExpiry(in.roadworthinessExpiry());
        v.setOdometerKm(in.odometerKm());
        v.setServiceIntervalKm(in.serviceIntervalKm());
        v.setServiceIntervalMonths(in.serviceIntervalMonths());
        v.setLastServiceDate(in.lastServiceDate());
        v.setLastServiceOdometerKm(in.lastServiceOdometerKm());
        v.setNotes(blankToNull(in.notes()));
    }

    // ---- maintenance ----

    @Transactional(readOnly = true)
    public List<MaintenanceResponse> maintenance(Long vehicleId) {
        return maintenance.findByVehicleOrderByDoneOnDescIdDesc(vehicle(vehicleId)).stream().map(FleetService::toResponse).toList();
    }

    /** Logs work on a vehicle. A service restarts the reminder; any reading moves the odometer forward. */
    @Transactional
    public MaintenanceResponse addMaintenance(Long vehicleId, MaintenanceInput in, User by) {
        Vehicle v = vehicle(vehicleId);
        if (in.doneOn().isAfter(today())) throw new IllegalArgumentException("Record work once it has been done");
        if (in.service() && in.odometerKm() == null) throw new IllegalArgumentException("Enter the odometer reading at the service");
        MaintenanceRecord m = maintenance.save(MaintenanceRecord.builder()
                .vehicle(v).doneOn(in.doneOn()).workDone(in.workDone().trim())
                .cost(in.cost().setScale(2, RoundingMode.HALF_UP)).odometerKm(in.odometerKm()).service(in.service())
                .recordedBy(displayName(by)).build());
        if (in.odometerKm() != null && in.odometerKm() > v.getOdometerKm()) v.setOdometerKm(in.odometerKm());
        if (in.service() && (v.getLastServiceDate() == null || !in.doneOn().isBefore(v.getLastServiceDate()))) {
            v.setLastServiceDate(in.doneOn());
            v.setLastServiceOdometerKm(in.odometerKm());
        }
        return toResponse(m);
    }

    // ---- drivers ----

    @Transactional(readOnly = true)
    public List<DriverResponse> drivers() {
        LocalDate today = today();
        return drivers.findAllByOrderByIdAsc().stream().map(d -> toResponse(d, today))
                .sorted(Comparator.comparing(DriverResponse::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Transactional
    public DriverResponse createDriver(DriverInput in) {
        StaffProfile s = staffProfiles.findById(in.staffProfileId()).orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        if (drivers.existsByStaffProfileId(s.getId())) throw new IllegalArgumentException(staffName(s) + " is already a driver");
        Driver d = drivers.save(Driver.builder().staffProfile(s).licenceNumber(in.licenceNumber().trim())
                .licenceExpiry(in.licenceExpiry()).active(in.active()).build());
        return toResponse(d, today());
    }

    @Transactional
    public DriverResponse updateDriver(Long id, DriverInput in) {
        Driver d = drivers.findById(id).orElseThrow(() -> new NoSuchElementException("Driver not found"));
        if (!d.getStaffProfile().getId().equals(in.staffProfileId())) throw new IllegalArgumentException("Add a new driver for a different staff member");
        d.setLicenceNumber(in.licenceNumber().trim());
        d.setLicenceExpiry(in.licenceExpiry());
        d.setActive(in.active());
        return toResponse(d, today());
    }

    // ---- reminders and options ----

    /** Every reminder across the fleet, the most urgent first. */
    @Transactional(readOnly = true)
    public List<Alert> alerts() {
        LocalDate today = today();
        List<Alert> out = new ArrayList<>();
        vehicles.findAllByOrderByPlateNumberAsc().forEach(v -> out.addAll(vehicleAlerts(v, today)));
        drivers.findAllByOrderByIdAsc().stream().filter(Driver::isActive).forEach(d -> out.addAll(driverAlerts(d, today)));
        out.sort(Comparator.comparing(Alert::overdue).reversed()
                .thenComparing(a -> a.dueDate() == null ? LocalDate.MIN : a.dueDate()));
        return out;
    }

    @Transactional(readOnly = true)
    public FleetOptions options() {
        Set<Long> linked = new HashSet<>();
        vehicles.findAll().forEach(v -> { if (v.getPropertyItem() != null) linked.add(v.getPropertyItem().getId()); });
        List<StaffOption> staff = staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), staffName(s), s.getStaffNumber(), unitName(s)))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER)).toList();
        // Linked items stay in the list so the vehicle already holding one can keep it.
        List<PropertyOption> property = propertyItems.findAllByOrderByTagNumberAsc().stream()
                .filter(p -> p.getCategory() == PropertyCategory.VEHICLE)
                .map(p -> new PropertyOption(p.getId(), p.getTagNumber(), p.getName() + (linked.contains(p.getId()) ? " (linked)" : "")))
                .toList();
        return new FleetOptions(staff, property);
    }

    static List<Alert> vehicleAlerts(Vehicle v, LocalDate today) {
        List<Alert> out = new ArrayList<>();
        expiry(out, "INSURANCE", v.getPlateNumber(), "Insurance", v.getInsuranceExpiry(), today);
        expiry(out, "ROADWORTHINESS", v.getPlateNumber(), "Road-worthiness certificate", v.getRoadworthinessExpiry(), today);
        serviceAlert(v, today).ifPresent(out::add);
        return out;
    }

    static List<Alert> driverAlerts(Driver d, LocalDate today) {
        List<Alert> out = new ArrayList<>();
        expiry(out, "LICENCE", driverName(d), "Driving licence", d.getLicenceExpiry(), today);
        return out;
    }

    private static void expiry(List<Alert> out, String kind, String subject, String what, LocalDate expiry, LocalDate today) {
        if (expiry == null || expiry.isAfter(today.plusDays(EXPIRY_WARNING_DAYS))) return;
        boolean expired = expiry.isBefore(today);
        out.add(new Alert(kind, subject, what + (expired ? " expired on " : " expires on ") + expiry, expiry, expired));
    }

    /** The next service is due at the last service's reading plus the interval in km, or its date plus the interval in months. */
    static Integer nextServiceKm(Vehicle v) {
        return v.getServiceIntervalKm() == null || v.getLastServiceOdometerKm() == null ? null : v.getLastServiceOdometerKm() + v.getServiceIntervalKm();
    }

    static LocalDate nextServiceDate(Vehicle v) {
        return v.getServiceIntervalMonths() == null || v.getLastServiceDate() == null ? null : v.getLastServiceDate().plusMonths(v.getServiceIntervalMonths());
    }

    /** A service reminder when the vehicle is within {@value #SERVICE_WARNING_KM} km or {@value #EXPIRY_WARNING_DAYS} days of the next service, whichever comes first. */
    static Optional<Alert> serviceAlert(Vehicle v, LocalDate today) {
        if (v.getServiceIntervalKm() == null && v.getServiceIntervalMonths() == null) return Optional.empty();
        if (v.getLastServiceDate() == null && v.getLastServiceOdometerKm() == null) {
            return Optional.of(new Alert("SERVICE", v.getPlateNumber(), "No service on record: log the last service to start reminders", null, false));
        }
        Integer dueKm = nextServiceKm(v);
        LocalDate dueDate = nextServiceDate(v);
        boolean overKm = dueKm != null && v.getOdometerKm() >= dueKm;
        boolean overDate = dueDate != null && dueDate.isBefore(today);
        boolean soonKm = dueKm != null && v.getOdometerKm() >= dueKm - SERVICE_WARNING_KM;
        boolean soonDate = dueDate != null && !dueDate.isAfter(today.plusDays(EXPIRY_WARNING_DAYS));
        if (!soonKm && !soonDate) return Optional.empty();
        List<String> when = new ArrayList<>();
        if (dueKm != null) when.add("at " + dueKm + " km (now " + v.getOdometerKm() + " km)");
        if (dueDate != null) when.add("by " + dueDate);
        boolean overdue = overKm || overDate;
        return Optional.of(new Alert("SERVICE", v.getPlateNumber(), (overdue ? "Service overdue: it was due " : "Service due ") + String.join(" or ", when),
                dueDate, overdue));
    }

    // ---- helpers ----

    private VehicleResponse toResponse(Vehicle v, LocalDate today) {
        PropertyItem p = v.getPropertyItem();
        return new VehicleResponse(v.getId(), v.getPlateNumber(), v.getMake(), v.getModel(), v.getType(), v.getSeats(),
                v.getStatus(), p == null ? null : p.getId(), p == null ? null : p.getTagNumber(), v.getInsuranceExpiry(),
                v.getRoadworthinessExpiry(), v.getOdometerKm(), v.getServiceIntervalKm(), v.getServiceIntervalMonths(),
                v.getLastServiceDate(), v.getLastServiceOdometerKm(), nextServiceKm(v), nextServiceDate(v), v.getNotes(),
                vehicleAlerts(v, today));
    }

    private static DriverResponse toResponse(Driver d, LocalDate today) {
        StaffProfile s = d.getStaffProfile();
        return new DriverResponse(d.getId(), s.getId(), staffName(s), s.getStaffNumber(), unitName(s), d.getLicenceNumber(),
                d.getLicenceExpiry(), d.isActive(), d.isActive() ? driverAlerts(d, today) : List.of());
    }

    private static MaintenanceResponse toResponse(MaintenanceRecord m) {
        return new MaintenanceResponse(m.getId(), m.getVehicle().getId(), m.getDoneOn(), m.getWorkDone(), m.getCost(),
                m.getOdometerKm(), m.isService(), m.getRecordedBy());
    }

    private static String plate(String raw) { return raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " "); }

    Vehicle vehicle(Long id) { return vehicles.findById(id).orElseThrow(() -> new NoSuchElementException("Vehicle not found")); }

    private LocalDate today() { return LocalDate.now(clock); }
}
