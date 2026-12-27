package com.uniservice.transport.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import com.uniservice.transport.dto.TransportDtos.*;
import com.uniservice.transport.entity.*;
import com.uniservice.transport.repository.*;
import com.uniservice.travel.entity.TravelRequest;
import com.uniservice.travel.entity.TravelStatus;
import com.uniservice.travel.repository.TravelRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

import static com.uniservice.transport.service.TransportNames.*;

/**
 * Transport requests. A request goes to the requester's head of unit (found the way travel and leave find theirs),
 * then to the transport officer, who assigns a vehicle and a driver. A request for an approved duty-travel trip skips
 * the head, who approved the trip already. A vehicle or driver can be on only one booking at a time. The driver (or
 * the officer) logs the odometer out and in, the actual times and any fuel bought.
 */
@Service
@RequiredArgsConstructor
public class TransportService {

    static final String MANAGE = "TRANSPORT_MANAGE";
    static final String OFFICER_ROLE = "TRANSPORT_OFFICER";
    /** Bookings that hold a vehicle and driver. */
    static final List<TransportStatus> BOOKED = List.of(TransportStatus.ASSIGNED, TransportStatus.IN_PROGRESS);
    /** Requests that went ahead (or will), for the board and reports. */
    static final List<TransportStatus> GOING = List.of(TransportStatus.ASSIGNED, TransportStatus.IN_PROGRESS, TransportStatus.COMPLETED);
    static final int UPCOMING_TRIP_DAYS = 2;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.UK);

    private final TransportRequestRepository requests;
    private final VehicleRepository vehicles;
    private final DriverRepository drivers;
    private final FuelPurchaseRepository fuel;
    private final StaffProfileRepository staffProfiles;
    private final TravelRequestRepository travelRequests;
    private final UserRepository users;
    private final FileStorageService storage;
    private final NotificationService notifications;
    private final FleetService fleet;
    private final Clock clock;

    // ---- requester ----

    @Transactional(readOnly = true)
    public Me me(User user) {
        Optional<StaffProfile> me = staffProfiles.findByUser(user);
        boolean driver = me.flatMap(drivers::findByStaffProfile).filter(Driver::isActive).isPresent();
        LocalDate today = today();
        List<TravelOption> travel = me.map(p -> travelRequests.findByStaffProfileOrderByDepartureDateDescIdDesc(p).stream()
                .filter(t -> t.getStatus() == TravelStatus.APPROVED && !t.getReturnDate().isBefore(today))
                .map(t -> new TravelOption(t.getId(), t.getDestination(), t.getDepartureDate(), t.getReturnDate()))
                .toList()).orElse(List.of());
        return new Me(driver, requests.countByStatusAndHeadApprover(TransportStatus.PENDING_HEAD, user), travel);
    }

    @Transactional(readOnly = true)
    public List<TransportResponse> mine(User user) {
        return requests.findByStaffProfileOrderByDepartAtDescIdDesc(myProfile(user)).stream().map(this::toResponse).toList();
    }

    @Transactional
    public TransportResponse create(User user, RequestInput in) {
        StaffProfile me = myProfile(user);
        if (!in.returnAt().isAfter(in.departAt())) throw new IllegalArgumentException("The time back must be after the time out");
        if (in.departAt().isBefore(now())) throw new IllegalArgumentException("The trip cannot start in the past");
        TravelRequest travel = null;
        if (in.travelRequestId() != null) {
            travel = travelRequests.findById(in.travelRequestId()).orElseThrow(() -> new NoSuchElementException("Travel request not found"));
            User owner = travel.getStaffProfile().getUser();
            if (owner == null || !owner.getId().equals(user.getId())) throw new AccessDeniedException("That travel request is not yours");
            if (travel.getStatus() != TravelStatus.APPROVED) throw new IllegalArgumentException("Only an approved travel request can be linked");
            if (in.departAt().toLocalDate().isBefore(travel.getDepartureDate().minusDays(1))
                    || in.returnAt().toLocalDate().isAfter(travel.getReturnDate().plusDays(1))) {
                throw new IllegalArgumentException("The transport must fall within the trip, " + travel.getDepartureDate() + " to " + travel.getReturnDate());
            }
        }
        // An approved trip has already been through the head of unit: do not ask again.
        Optional<User> head = travel != null ? Optional.empty() : headFor(me);
        TransportRequest r = requests.save(TransportRequest.builder()
                .staffProfile(me).travelRequest(travel).purpose(in.purpose().trim()).pickup(in.pickup().trim())
                .destination(in.destination().trim()).departAt(in.departAt()).returnAt(in.returnAt())
                .passengers(in.passengers()).headApprover(head.orElse(null))
                .status(head.isPresent() ? TransportStatus.PENDING_HEAD : TransportStatus.PENDING_OFFICER)
                .build());
        String who = displayName(user);
        if (head.isPresent()) {
            notifications.notify(head.get(), who + " has asked for transport to " + r.getDestination() + " on " + when(r.getDepartAt()) + ". It awaits your review.", "/transport/approvals");
        } else {
            notifyOfficers(who + " needs transport to " + r.getDestination() + " on " + when(r.getDepartAt())
                    + (travel != null ? " for approved travel request #" + travel.getId() : " (no head of unit on record)") + ".");
        }
        return toResponse(r);
    }

    @Transactional
    public TransportResponse withdraw(Long id, User user) {
        TransportRequest r = find(id);
        if (!isOwner(r, user)) throw new AccessDeniedException("This transport request is not yours");
        if (!(isPending(r) || r.getStatus() == TransportStatus.ASSIGNED)) throw new IllegalArgumentException("This request can no longer be withdrawn");
        notifyDriver(r, staffName(r.getStaffProfile()) + " withdrew the trip to " + r.getDestination() + " on " + when(r.getDepartAt()) + ".");
        r.setStatus(TransportStatus.WITHDRAWN);
        r.setWithdrawnAt(clock.instant());
        return toResponse(r);
    }

    // ---- head of unit ----

    @Transactional(readOnly = true)
    public List<TransportResponse> headQueue(User user) {
        return requests.findByStatusAndHeadApproverOrderByDepartAtAsc(TransportStatus.PENDING_HEAD, user).stream().map(this::toResponse).toList();
    }

    @Transactional
    public TransportResponse headDecide(Long id, Decision d, User user) {
        TransportRequest r = find(id);
        if (isOwner(r, user)) throw new AccessDeniedException("You cannot decide your own transport request");
        if (r.getHeadApprover() == null || !r.getHeadApprover().getId().equals(user.getId())) {
            throw new AccessDeniedException("Only the requester's head of unit can review this request");
        }
        if (r.getStatus() != TransportStatus.PENDING_HEAD) throw new IllegalArgumentException("This request is no longer waiting for the head of unit");
        String by = displayName(user);
        r.setHeadDecidedBy(by);
        r.setHeadDecidedAt(clock.instant());
        r.setHeadComment(blankToNull(d.comment()));
        if (d.approve()) {
            r.setStatus(TransportStatus.PENDING_OFFICER);
            notifyOfficers(staffName(r.getStaffProfile()) + "'s transport to " + r.getDestination() + " on " + when(r.getDepartAt())
                    + " was approved by " + by + " and needs a vehicle and driver.");
            notifyRequester(r, by + " approved your transport request. The transport officer will assign a vehicle.");
        } else {
            requireReason(d.comment());
            r.setStatus(TransportStatus.REJECTED);
            notifyRequester(r, by + " did not approve your transport to " + r.getDestination() + ": " + r.getHeadComment());
        }
        return toResponse(r);
    }

    // ---- transport officer ----

    @Transactional(readOnly = true)
    public List<TransportResponse> manage(TransportStatus status, LocalDate from, LocalDate to) {
        return requests.findTop1000ByOrderByDepartAtDescIdDesc().stream()
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> from == null || !r.getReturnAt().toLocalDate().isBefore(from))
                .filter(r -> to == null || !r.getDepartAt().toLocalDate().isAfter(to))
                .map(this::toResponse).toList();
    }

    /** Vehicles with enough seats and valid papers, and drivers with a valid licence, free for the whole trip. */
    @Transactional(readOnly = true)
    public Suggestions suggestions(Long id) {
        TransportRequest r = find(id);
        List<TransportRequest> clashes = overlapping(r);
        Set<Long> busyVehicles = new HashSet<>(), busyDrivers = new HashSet<>();
        clashes.forEach(c -> {
            if (c.getVehicle() != null) busyVehicles.add(c.getVehicle().getId());
            if (c.getDriver() != null) busyDrivers.add(c.getDriver().getId());
        });
        List<VehicleOption> vs = vehicles.findAllByOrderByPlateNumberAsc().stream()
                .filter(v -> !busyVehicles.contains(v.getId()) && vehicleProblem(v, r) == null)
                .sorted(Comparator.comparingInt(Vehicle::getSeats).thenComparing(Vehicle::getPlateNumber))
                .map(TransportService::option).toList();
        List<DriverOption> ds = drivers.findAllByOrderByIdAsc().stream()
                .filter(d -> !busyDrivers.contains(d.getId()) && driverProblem(d, r) == null)
                .map(d -> new DriverOption(d.getId(), driverName(d), d.getLicenceExpiry()))
                .sorted(Comparator.comparing(DriverOption::name, String.CASE_INSENSITIVE_ORDER)).toList();
        return new Suggestions(vs, ds);
    }

    /** Books a vehicle and driver for an approved request, or moves an existing booking to another vehicle or driver. */
    @Transactional
    public TransportResponse assign(Long id, AssignInput in, User user) {
        TransportRequest r = find(id);
        if (isOwner(r, user)) throw new AccessDeniedException("You cannot assign transport to your own request");
        if (r.getStatus() == TransportStatus.PENDING_HEAD) throw new IllegalArgumentException("The head of unit has not reviewed this request yet");
        if (r.getStatus() != TransportStatus.PENDING_OFFICER && r.getStatus() != TransportStatus.ASSIGNED) {
            throw new IllegalArgumentException("Only an approved request that has not started can be assigned");
        }
        Vehicle v = vehicles.findById(in.vehicleId()).orElseThrow(() -> new NoSuchElementException("Vehicle not found"));
        Driver d = drivers.findById(in.driverId()).orElseThrow(() -> new NoSuchElementException("Driver not found"));
        String problem = vehicleProblem(v, r);
        if (problem != null) throw new IllegalArgumentException(problem);
        problem = driverProblem(d, r);
        if (problem != null) throw new IllegalArgumentException(problem);
        for (TransportRequest other : overlapping(r)) {
            if (other.getVehicle() != null && other.getVehicle().getId().equals(v.getId())) {
                throw new IllegalArgumentException(v.getPlateNumber() + " is already booked from " + when(other.getDepartAt()) + " to " + when(other.getReturnAt()) + " (request #" + other.getId() + ")");
            }
            if (other.getDriver() != null && other.getDriver().getId().equals(d.getId())) {
                throw new IllegalArgumentException(driverName(d) + " is already driving from " + when(other.getDepartAt()) + " to " + when(other.getReturnAt()) + " (request #" + other.getId() + ")");
            }
        }
        Driver previous = r.getDriver();
        r.setVehicle(v);
        r.setDriver(d);
        r.setStatus(TransportStatus.ASSIGNED);
        r.setOfficerDecidedBy(displayName(user));
        r.setOfficerDecidedAt(clock.instant());
        r.setOfficerComment(blankToNull(in.comment()));
        String trip = r.getDestination() + " on " + when(r.getDepartAt());
        notifyRequester(r, "Transport to " + trip + " is booked: " + label(v) + ", driven by " + driverName(d) + ". Pick-up: " + r.getPickup() + ".");
        notifyDriver(r, "You are driving " + label(v) + " to " + trip + ", picking up at " + r.getPickup() + ". See My trips.");
        if (previous != null && !previous.getId().equals(d.getId()) && previous.getStaffProfile().getUser() != null) {
            notifications.notify(previous.getStaffProfile().getUser(), "You are no longer driving the trip to " + trip + ".", "/my-trips");
        }
        return toResponse(r);
    }

    @Transactional
    public TransportResponse officerReject(Long id, ReasonInput in, User user) {
        TransportRequest r = find(id);
        if (isOwner(r, user)) throw new AccessDeniedException("You cannot decide your own transport request");
        if (r.getStatus() != TransportStatus.PENDING_OFFICER) throw new IllegalArgumentException("This request is not waiting for the transport officer");
        r.setStatus(TransportStatus.REJECTED);
        r.setOfficerDecidedBy(displayName(user));
        r.setOfficerDecidedAt(clock.instant());
        r.setOfficerComment(in.reason().trim());
        notifyRequester(r, "The transport officer could not provide transport to " + r.getDestination() + ": " + r.getOfficerComment());
        return toResponse(r);
    }

    @Transactional
    public TransportResponse cancel(Long id, ReasonInput in, User user) {
        TransportRequest r = find(id);
        if (r.getStatus() != TransportStatus.ASSIGNED) throw new IllegalArgumentException("Only a booked trip that has not started can be cancelled");
        r.setStatus(TransportStatus.CANCELLED);
        r.setOfficerDecidedBy(displayName(user));
        r.setOfficerDecidedAt(clock.instant());
        r.setOfficerComment(in.reason().trim());
        String msg = "The trip to " + r.getDestination() + " on " + when(r.getDepartAt()) + " was cancelled: " + r.getOfficerComment();
        notifyRequester(r, msg);
        notifyDriver(r, msg);
        return toResponse(r);
    }

    /** Each vehicle's bookings in the week from {@code weekStart} (a Monday by default). */
    @Transactional(readOnly = true)
    public Board board(LocalDate weekStart) {
        LocalDate start = weekStart != null ? weekStart : today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(7);
        List<TransportRequest> inWeek = requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(GOING, end.atStartOfDay(), start.atStartOfDay());
        Map<Long, List<Booking>> byVehicle = new HashMap<>();
        inWeek.stream().filter(r -> r.getVehicle() != null).sorted(Comparator.comparing(TransportRequest::getDepartAt))
                .forEach(r -> byVehicle.computeIfAbsent(r.getVehicle().getId(), k -> new ArrayList<>()).add(new Booking(
                        r.getId(), r.getDepartAt(), r.getReturnAt(), r.getStatus(), r.getDestination(), staffName(r.getStaffProfile()),
                        r.getDriver() == null ? null : driverName(r.getDriver()))));
        List<BoardRow> rows = vehicles.findAllByOrderByPlateNumberAsc().stream()
                .map(v -> new BoardRow(option(v), byVehicle.getOrDefault(v.getId(), List.of()))).toList();
        return new Board(start, end.minusDays(1), rows, requests.countByStatus(TransportStatus.PENDING_OFFICER));
    }

    // ---- driver's trips and the trip log ----

    @Transactional(readOnly = true)
    public List<TransportResponse> myTrips(User user) {
        Driver d = myDriver(user);
        return requests.findByDriverOrderByDepartAtDesc(d).stream()
                .filter(r -> r.getStatus() != TransportStatus.WITHDRAWN && r.getStatus() != TransportStatus.CANCELLED)
                .map(this::toResponse).toList();
    }

    @Transactional
    public TransportResponse startTrip(Long id, StartTripInput in, User user, boolean manager) {
        TransportRequest r = find(id);
        requireCanLog(r, user, manager);
        if (r.getStatus() != TransportStatus.ASSIGNED) throw new IllegalArgumentException("Only a booked trip can be started");
        Vehicle v = r.getVehicle();
        if (in.odometerOut() < v.getOdometerKm()) {
            throw new IllegalArgumentException("The odometer cannot read less than the last reading for " + v.getPlateNumber() + ", " + v.getOdometerKm() + " km");
        }
        if (in.actualDepartAt().isAfter(now().plusMinutes(5))) throw new IllegalArgumentException("Log the trip once it has started");
        r.setOdometerOut(in.odometerOut());
        r.setActualDepartAt(in.actualDepartAt());
        r.setLoggedBy(displayName(user));
        r.setStatus(TransportStatus.IN_PROGRESS);
        v.setOdometerKm(in.odometerOut());
        if (v.getStatus() == VehicleStatus.AVAILABLE) v.setStatus(VehicleStatus.IN_USE);
        return toResponse(r);
    }

    @Transactional
    public TransportResponse finishTrip(Long id, FinishTripInput in, User user, boolean manager) {
        TransportRequest r = find(id);
        requireCanLog(r, user, manager);
        if (r.getStatus() != TransportStatus.IN_PROGRESS) throw new IllegalArgumentException("Log the odometer out before finishing the trip");
        if (in.odometerIn() < r.getOdometerOut()) throw new IllegalArgumentException("The odometer in cannot be less than the odometer out (" + r.getOdometerOut() + " km)");
        if (!in.actualReturnAt().isAfter(r.getActualDepartAt())) throw new IllegalArgumentException("The time back must be after the time out");
        if (in.actualReturnAt().isAfter(now().plusMinutes(5))) throw new IllegalArgumentException("Log the return once the vehicle is back");
        r.setOdometerIn(in.odometerIn());
        r.setActualReturnAt(in.actualReturnAt());
        r.setTripNotes(blankToNull(in.notes()));
        r.setLoggedBy(displayName(user));
        r.setStatus(TransportStatus.COMPLETED);
        Vehicle v = r.getVehicle();
        if (in.odometerIn() > v.getOdometerKm()) v.setOdometerKm(in.odometerIn());
        if (v.getStatus() == VehicleStatus.IN_USE && requests.findByVehicleAndStatusOrderByDepartAtDesc(v, TransportStatus.IN_PROGRESS).stream().allMatch(o -> o.getId().equals(r.getId()))) {
            v.setStatus(VehicleStatus.AVAILABLE);
        }
        FleetService.vehicleAlerts(v, today()).stream().filter(a -> a.kind().equals("SERVICE")).findFirst()
                .ifPresent(a -> notifyOfficers(v.getPlateNumber() + ": " + a.message()));
        return toResponse(r);
    }

    @Transactional
    public TransportResponse addFuel(Long id, LocalDate boughtOn, BigDecimal litres, BigDecimal amount, MultipartFile receipt, User user, boolean manager) {
        TransportRequest r = find(id);
        requireCanLog(r, user, manager);
        if (r.getStatus() != TransportStatus.IN_PROGRESS && r.getStatus() != TransportStatus.COMPLETED) {
            throw new IllegalArgumentException("Fuel can be logged once the trip has started");
        }
        if (litres == null || litres.signum() <= 0) throw new IllegalArgumentException("Enter the litres bought");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Enter what the fuel cost");
        LocalDate on = boughtOn != null ? boughtOn : today();
        if (on.isAfter(today())) throw new IllegalArgumentException("The fuel cannot be bought in the future");
        StoredDocument stored = receipt == null || receipt.isEmpty() ? null : storage.store(receipt, user);
        fuel.save(FuelPurchase.builder().request(r).vehicle(r.getVehicle()).boughtOn(on)
                .litres(litres.setScale(2, RoundingMode.HALF_UP)).amount(amount.setScale(2, RoundingMode.HALF_UP))
                .receipt(stored).recordedBy(displayName(user)).build());
        return toResponse(r);
    }

    @Transactional(readOnly = true)
    public StoredDocument receipt(Long requestId, Long fuelId, User user, boolean manager) {
        TransportRequest r = find(requestId);
        requireCanSee(r, user, manager);
        FuelPurchase f = fuel.findById(fuelId).filter(x -> x.getRequest().getId().equals(r.getId()))
                .orElseThrow(() -> new NoSuchElementException("Fuel record not found"));
        if (f.getReceipt() == null) throw new NoSuchElementException("No receipt was attached");
        f.getReceipt().getOriginalFilename(); // load it inside the transaction
        return f.getReceipt();
    }

    // ---- shared ----

    @Transactional(readOnly = true)
    public TransportResponse get(Long id, User user, boolean manager) {
        TransportRequest r = find(id);
        requireCanSee(r, user, manager);
        return toResponse(r);
    }

    /** What transport puts in "Waiting for you": the head's queue, a driver's trips to drive or log and the officer's queue and reminders. */
    @Transactional(readOnly = true)
    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        LocalDate today = today();
        LocalDateTime now = now();
        List<PendingAction> out = new ArrayList<>();
        long toReview = requests.countByStatusAndHeadApprover(TransportStatus.PENDING_HEAD, user);
        if (toReview > 0) out.add(PendingAction.queue("Transport", "Transport requests to review", "/transport/approvals", toReview));
        staffProfiles.findByUser(user).flatMap(drivers::findByStaffProfile).ifPresent(d -> requests.findByDriverOrderByDepartAtDesc(d).forEach(r -> {
            boolean booked = BOOKED.contains(r.getStatus());
            if (booked && r.getReturnAt().isBefore(now)) {
                out.add(PendingAction.item("Transport", "Complete the trip log: " + r.getDestination(),
                        "Record the odometer, times and fuel for the trip on " + when(r.getDepartAt()), "/my-trips", r.getReturnAt().toLocalDate(), today));
            } else if (r.getStatus() == TransportStatus.ASSIGNED && !r.getDepartAt().toLocalDate().isAfter(today.plusDays(UPCOMING_TRIP_DAYS))) {
                out.add(PendingAction.item("Transport", "Upcoming trip: " + r.getDestination(),
                        r.getVehicle().getPlateNumber() + ", leaving " + when(r.getDepartAt()) + " from " + r.getPickup(), "/my-trips", r.getDepartAt().toLocalDate(), today));
            }
        }));
        if (authorities.contains(MANAGE)) {
            long waiting = requests.countByStatus(TransportStatus.PENDING_OFFICER);
            if (waiting > 0) out.add(PendingAction.queue("Transport", "Transport requests to assign", "/transport/manage", waiting));
            long reminders = fleet.alerts().size();
            if (reminders > 0) out.add(PendingAction.queue("Transport", "Fleet reminders (papers, services, licences)", "/transport/manage", reminders));
        }
        return out;
    }

    // ---- rules ----

    /** Why the vehicle cannot take this trip, or null if it can. */
    static String vehicleProblem(Vehicle v, TransportRequest r) {
        if (v.getStatus() == VehicleStatus.UNDER_REPAIR || v.getStatus() == VehicleStatus.OUT_OF_SERVICE) {
            return v.getPlateNumber() + " is " + (v.getStatus() == VehicleStatus.UNDER_REPAIR ? "under repair" : "out of service");
        }
        if (v.getSeats() < r.getPassengers()) {
            return v.getPlateNumber() + " has " + v.getSeats() + " passenger seats; the trip needs " + r.getPassengers();
        }
        LocalDate back = r.getReturnAt().toLocalDate();
        if (v.getInsuranceExpiry() != null && v.getInsuranceExpiry().isBefore(back)) return v.getPlateNumber() + "'s insurance runs out on " + v.getInsuranceExpiry();
        if (v.getRoadworthinessExpiry() != null && v.getRoadworthinessExpiry().isBefore(back)) return v.getPlateNumber() + "'s road-worthiness certificate runs out on " + v.getRoadworthinessExpiry();
        return null;
    }

    /** Why the driver cannot take this trip, or null if they can. */
    static String driverProblem(Driver d, TransportRequest r) {
        if (!d.isActive()) return driverName(d) + " is not an active driver";
        if (d.getLicenceExpiry().isBefore(r.getReturnAt().toLocalDate())) return driverName(d) + "'s driving licence runs out on " + d.getLicenceExpiry();
        return null;
    }

    /** Other bookings whose time out to back overlaps this request's (touching end to start is not an overlap). */
    private List<TransportRequest> overlapping(TransportRequest r) {
        return requests.findByStatusInAndDepartAtBeforeAndReturnAtAfter(BOOKED, r.getReturnAt(), r.getDepartAt()).stream()
                .filter(o -> !o.getId().equals(r.getId()))
                .filter(o -> o.getDepartAt().isBefore(r.getReturnAt()) && o.getReturnAt().isAfter(r.getDepartAt()))
                .toList();
    }

    /** The head of the requester's unit, or of the nearest unit above with a head who is not the requester. */
    Optional<User> headFor(StaffProfile profile) {
        Long self = profile.getUser() == null ? null : profile.getUser().getId();
        for (OrgUnit unit = profile.getOrgUnit(); unit != null; unit = unit.getParent()) {
            User head = unit.getHead();
            if (head != null && !head.getId().equals(self)) return Optional.of(head);
        }
        return Optional.empty();
    }

    private void requireCanLog(TransportRequest r, User user, boolean manager) {
        if (manager || isDriver(r, user)) return;
        throw new AccessDeniedException("Only the assigned driver or the transport officer can log this trip");
    }

    private void requireCanSee(TransportRequest r, User user, boolean manager) {
        if (manager || isOwner(r, user) || isDriver(r, user)) return;
        if (r.getHeadApprover() != null && r.getHeadApprover().getId().equals(user.getId())) return;
        throw new AccessDeniedException("You cannot see this transport request");
    }

    private static boolean isOwner(TransportRequest r, User user) {
        User owner = r.getStaffProfile().getUser();
        return owner != null && owner.getId().equals(user.getId());
    }

    private static boolean isDriver(TransportRequest r, User user) {
        User u = r.getDriver() == null ? null : r.getDriver().getStaffProfile().getUser();
        return u != null && u.getId().equals(user.getId());
    }

    private static boolean isPending(TransportRequest r) {
        return r.getStatus() == TransportStatus.PENDING_HEAD || r.getStatus() == TransportStatus.PENDING_OFFICER;
    }

    private static void requireReason(String comment) {
        if (comment == null || comment.isBlank()) throw new IllegalArgumentException("Give a reason for not approving");
    }

    // ---- notifications ----

    private void notifyOfficers(String message) {
        Map<Long, User> to = new LinkedHashMap<>();
        users.findByRoles_NameAndEnabledTrue(OFFICER_ROLE).forEach(u -> to.putIfAbsent(u.getId(), u));
        if (to.isEmpty()) users.findByRoles_NameAndEnabledTrue("HR_ADMIN").forEach(u -> to.putIfAbsent(u.getId(), u));
        to.values().forEach(u -> notifications.notify(u, message, "/transport/manage"));
    }

    private void notifyRequester(TransportRequest r, String message) {
        User u = r.getStaffProfile().getUser();
        if (u != null) notifications.notify(u, message, "/my-transport");
    }

    private void notifyDriver(TransportRequest r, String message) {
        User u = r.getDriver() == null ? null : r.getDriver().getStaffProfile().getUser();
        if (u != null) notifications.notify(u, message, "/my-trips");
    }

    // ---- mapping ----

    static VehicleOption option(Vehicle v) {
        return new VehicleOption(v.getId(), v.getPlateNumber(), label(v), v.getType(), v.getSeats(), v.getStatus());
    }

    private TransportResponse toResponse(TransportRequest r) {
        StaffProfile s = r.getStaffProfile();
        List<FuelResponse> fuelRows = r.getStatus() == TransportStatus.IN_PROGRESS || r.getStatus() == TransportStatus.COMPLETED
                ? fuel.findByRequestOrderByBoughtOnAscIdAsc(r).stream().map(f -> new FuelResponse(f.getId(), f.getBoughtOn(), f.getLitres(), f.getAmount(),
                        f.getReceipt() == null ? null : new FileInfo(f.getReceipt().getOriginalFilename(), f.getReceipt().getSizeBytes()), f.getRecordedBy())).toList()
                : List.of();
        BigDecimal litres = fuelRows.stream().map(FuelResponse::litres).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = fuelRows.stream().map(FuelResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Vehicle v = r.getVehicle();
        Driver d = r.getDriver();
        TravelRequest t = r.getTravelRequest();
        return new TransportResponse(r.getId(), s.getId(), staffName(s), s.getStaffNumber(), unitName(s),
                t == null ? null : t.getId(), t == null ? null : t.getDestination(), r.getPurpose(), r.getPickup(),
                r.getDestination(), r.getDepartAt(), r.getReturnAt(), r.getPassengers(), r.getStatus(),
                r.getHeadApprover() == null ? null : displayName(r.getHeadApprover()), r.getHeadDecidedBy(),
                r.getHeadDecidedAt(), r.getHeadComment(), r.getOfficerDecidedBy(), r.getOfficerDecidedAt(),
                r.getOfficerComment(), v == null ? null : v.getId(), v == null ? null : v.getPlateNumber(),
                v == null ? null : label(v), d == null ? null : d.getId(), d == null ? null : driverName(d),
                r.getWithdrawnAt(), r.getOdometerOut(), r.getOdometerIn(), r.distanceKm(), r.getActualDepartAt(),
                r.getActualReturnAt(), r.getTripNotes(), r.getLoggedBy(), fuelRows, litres, amount, r.getCreatedAt());
    }

    static String when(LocalDateTime t) { return t.format(WHEN); }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private Driver myDriver(User user) {
        return staffProfiles.findByUser(user).flatMap(drivers::findByStaffProfile)
                .orElseThrow(() -> new NoSuchElementException("You are not on the list of drivers"));
    }

    private TransportRequest find(Long id) {
        return requests.findById(id).orElseThrow(() -> new NoSuchElementException("Transport request not found"));
    }

    private LocalDate today() { return LocalDate.now(clock); }

    private LocalDateTime now() { return LocalDateTime.now(clock); }
}
