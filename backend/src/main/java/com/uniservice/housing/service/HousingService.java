package com.uniservice.housing.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.dashboard.dto.PendingAction;
import com.uniservice.housing.dto.HousingDtos.*;
import com.uniservice.housing.entity.*;
import com.uniservice.housing.repository.*;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import com.uniservice.storage.entity.StoredDocument;
import com.uniservice.storage.service.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * University quarters: the unit register, the waiting list, allocation and vacating, and maintenance requests.
 * Rent deductions through payroll live in {@link HousingRentService}.
 */
@Service
@RequiredArgsConstructor
public class HousingService {

    static final int POINTS_PER_GRADE = 10;
    static final int POINTS_PER_YEAR_OF_SERVICE = 2;
    static final int POINTS_PER_MONTH_ON_LIST = 1;
    public static final String POINTS_RULE = "Points = " + POINTS_PER_GRADE + " per grade level + "
            + POINTS_PER_YEAR_OF_SERVICE + " per completed year of service + " + POINTS_PER_MONTH_ON_LIST
            + " per full month on the list. Ties go to whoever applied first.";

    /** Statuses the housing officer can set by editing a unit; ALLOCATED only comes from allocating it. */
    private static final Set<UnitStatus> EDITABLE = EnumSet.of(UnitStatus.VACANT, UnitStatus.UNDER_REPAIR, UnitStatus.CONDEMNED);

    private final HousingUnitRepository units;
    private final HousingApplicationRepository applications;
    private final HousingAllocationRepository allocations;
    private final MaintenanceRequestRepository maintenance;
    private final RentChargeRepository rentCharges;
    private final StaffProfileRepository staffProfiles;
    private final UserRepository users;
    private final NotificationService notifications;
    private final FileStorageService storage;
    private final Clock clock;

    // ---- staff ----

    @Transactional(readOnly = true)
    public MyHousing mine(User user) {
        StaffProfile me = staffProfiles.findByUser(user).orElse(null);
        if (me == null) return new MyHousing(null, null, 0, POINTS_RULE, null, List.of(), List.of(), List.of());
        List<WaitingEntry> list = waitingEntries();
        HousingApplication app = applications.findByStaffProfileOrderByAppliedOnDescIdDesc(me).stream().findFirst().orElse(null);
        WaitingEntry standing = app == null ? null
                : list.stream().filter(e -> e.applicationId().equals(app.getId())).findFirst().orElse(null);
        List<HousingAllocation> mineAll = allocations.findByStaffProfileOrderByOccupiedOnDescIdDesc(me);
        HousingAllocation current = mineAll.stream().filter(HousingAllocation::isCurrent).findFirst().orElse(null);
        List<RentChargeResponse> charges = current == null ? List.of()
                : rentCharges.findByAllocationOrderByPeriodDesc(current).stream()
                .map(c -> new RentChargeResponse(c.getPeriod(), c.getAmount(), current.getUnit().address())).toList();
        return new MyHousing(app == null ? null : toResponse(app), standing, list.size(), POINTS_RULE,
                current == null ? null : toResponse(current),
                mineAll.stream().filter(a -> !a.isCurrent()).map(this::toResponse).toList(),
                maintenance.findByAllocationStaffProfileOrderByCreatedAtDescIdDesc(me).stream().map(this::toResponse).toList(),
                charges);
    }

    @Transactional
    public ApplicationResponse apply(ApplicationRequest req, User user) {
        StaffProfile me = myProfile(user);
        if (applications.findFirstByStaffProfileAndStatus(me, ApplicationStatus.WAITING).isPresent()) {
            throw new IllegalArgumentException("You are already on the housing waiting list");
        }
        if (allocations.findFirstByStaffProfileAndVacatedOnIsNull(me).isPresent()) {
            throw new IllegalArgumentException("You already occupy university quarters");
        }
        HousingApplication app = HousingApplication.builder().staffProfile(me).preferredType(req.preferredType())
                .preferredEstate(blankToNull(req.preferredEstate())).reason(blankToNull(req.reason()))
                .appliedOn(today()).status(ApplicationStatus.WAITING).build();
        app.setCreatedBy(user.getUsername());
        HousingApplication saved = applications.save(app);
        for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
            notifications.notify(hr, staffName(me) + " has applied for university housing.", "/housing");
        }
        return toResponse(saved);
    }

    @Transactional
    public ApplicationResponse withdraw(User user) {
        StaffProfile me = myProfile(user);
        HousingApplication app = applications.findFirstByStaffProfileAndStatus(me, ApplicationStatus.WAITING)
                .orElseThrow(() -> new IllegalArgumentException("You are not on the housing waiting list"));
        close(app, ApplicationStatus.WITHDRAWN, "Withdrawn by the applicant", user);
        return toResponse(applications.save(app));
    }

    @Transactional
    public MaintenanceResponse report(MaintenanceInput in, MultipartFile photo, User user) {
        StaffProfile me = myProfile(user);
        HousingAllocation current = allocations.findFirstByStaffProfileAndVacatedOnIsNull(me)
                .orElseThrow(() -> new IllegalArgumentException("You do not occupy university quarters"));
        if (photo != null && !photo.isEmpty()
                && (photo.getContentType() == null || !photo.getContentType().startsWith("image/"))) {
            throw new IllegalArgumentException("The photo must be an image");
        }
        StoredDocument stored = photo == null || photo.isEmpty() ? null : storage.store(photo, user);
        MaintenanceRequest r = MaintenanceRequest.builder().allocation(current).category(in.category())
                .description(in.description().trim()).urgency(in.urgency()).photo(stored)
                .status(MaintenanceStatus.REPORTED).build();
        r.setCreatedBy(user.getUsername());
        r.setCreatedAt(clock.instant());
        MaintenanceRequest saved = maintenance.save(r);
        if (in.urgency() == MaintenanceUrgency.EMERGENCY) {
            for (User hr : users.findByRoles_NameAndEnabledTrue("HR_ADMIN")) {
                notifications.notify(hr, "Emergency repair reported at " + current.getUnit().address() + ".", "/housing");
            }
        }
        return toResponse(saved);
    }

    /** The photo on a maintenance request, for its occupant or a housing officer. */
    @Transactional(readOnly = true)
    public StoredDocument photo(Long requestId, User user, boolean officer) {
        MaintenanceRequest r = findRequest(requestId);
        if (!officer) {
            StaffProfile me = myProfile(user);
            if (!r.getAllocation().getStaffProfile().getId().equals(me.getId())) {
                throw new AccessDeniedException("This is not your maintenance request");
            }
        }
        if (r.getPhoto() == null) throw new NoSuchElementException("This request has no photo");
        return r.getPhoto();
    }

    // ---- housing officer: units ----

    @Transactional(readOnly = true)
    public List<UnitResponse> listUnits() {
        Map<Long, HousingAllocation> open = currentByUnit();
        return units.findAllByOrderByEstateAscBlockAscUnitNumberAsc().stream()
                .map(u -> toResponse(u, open.get(u.getId()))).toList();
    }

    @Transactional
    public UnitResponse createUnit(UnitRequest req, User actor) {
        UnitStatus status = req.status() == null ? UnitStatus.VACANT : req.status();
        if (!EDITABLE.contains(status)) {
            throw new IllegalArgumentException("Add the unit first, then allocate it to an applicant");
        }
        HousingUnit u = new HousingUnit();
        apply(u, req);
        checkUnique(u, null);
        u.setStatus(status);
        u.setCreatedBy(actor.getUsername());
        u.setUpdatedBy(actor.getUsername());
        return toResponse(units.save(u), null);
    }

    @Transactional
    public UnitResponse updateUnit(Long id, UnitRequest req, User actor) {
        HousingUnit u = findUnit(id);
        UnitStatus status = req.status() == null ? u.getStatus() : req.status();
        if (status != u.getStatus()) {
            if (u.getStatus() == UnitStatus.ALLOCATED) {
                throw new IllegalArgumentException("This unit is occupied; record the occupant vacating first");
            }
            if (!EDITABLE.contains(status)) {
                throw new IllegalArgumentException("Use Allocate to give the unit to an applicant");
            }
        }
        apply(u, req);
        checkUnique(u, id);
        u.setStatus(status);
        u.setUpdatedBy(actor.getUsername());
        u.setUpdatedAt(Instant.now());
        HousingUnit saved = units.save(u);
        return toResponse(saved, allocations.findFirstByUnitAndVacatedOnIsNull(saved).orElse(null));
    }

    /** Removes a unit entered by mistake. One that was ever occupied keeps its history: condemn it instead. */
    @Transactional
    public void deleteUnit(Long id) {
        HousingUnit u = findUnit(id);
        if (allocations.existsByUnit(u)) {
            throw new IllegalArgumentException("This unit has an occupancy history; mark it condemned instead of deleting it");
        }
        units.delete(u);
    }

    @Transactional(readOnly = true)
    public List<AllocationResponse> unitHistory(Long id) {
        return allocations.findByUnitOrderByOccupiedOnDescIdDesc(findUnit(id)).stream().map(this::toResponse).toList();
    }

    // ---- housing officer: waiting list ----

    @Transactional(readOnly = true)
    public WaitingList waitingList() {
        return new WaitingList(POINTS_RULE, waitingEntries());
    }

    @Transactional
    public ApplicationResponse removeFromList(Long applicationId, RemoveRequest req, User actor) {
        HousingApplication app = findApplication(applicationId);
        if (app.getStatus() != ApplicationStatus.WAITING) {
            throw new IllegalArgumentException("This application is no longer on the waiting list");
        }
        close(app, ApplicationStatus.REMOVED, req.note().trim(), actor);
        HousingApplication saved = applications.save(app);
        notifyStaff(app.getStaffProfile(), "Your housing application was taken off the waiting list: " + req.note().trim(), "/my-housing");
        return toResponse(saved);
    }

    /** The waiting list in order: most points first, then earliest application. */
    List<WaitingEntry> waitingEntries() {
        LocalDate today = today();
        List<HousingApplication> waiting = new ArrayList<>(applications.findByStatus(ApplicationStatus.WAITING));
        Map<Long, int[]> scores = new HashMap<>();
        for (HousingApplication a : waiting) scores.put(a.getId(), score(a, today));
        waiting.sort(Comparator.<HousingApplication>comparingInt(a -> -scores.get(a.getId())[3])
                .thenComparing(HousingApplication::getAppliedOn)
                .thenComparing(HousingApplication::getId));
        List<WaitingEntry> out = new ArrayList<>();
        for (int i = 0; i < waiting.size(); i++) {
            HousingApplication a = waiting.get(i);
            int[] s = scores.get(a.getId());
            StaffProfile p = a.getStaffProfile();
            out.add(new WaitingEntry(a.getId(), i + 1, p.getId(), staffName(p), p.getStaffNumber(), p.getGradeLevel(),
                    yearsOfService(p, today), monthsOnList(a, today), s[0], s[1], s[2], s[3],
                    a.getPreferredType(), a.getPreferredEstate(), a.getReason(), a.getAppliedOn()));
        }
        return out;
    }

    /** Grade, service and waiting points, and their total. */
    static int[] score(HousingApplication a, LocalDate today) {
        StaffProfile p = a.getStaffProfile();
        int grade = (p.getGradeLevel() == null ? 0 : p.getGradeLevel()) * POINTS_PER_GRADE;
        int service = yearsOfService(p, today) * POINTS_PER_YEAR_OF_SERVICE;
        int waiting = monthsOnList(a, today) * POINTS_PER_MONTH_ON_LIST;
        return new int[]{grade, service, waiting, grade + service + waiting};
    }

    static int yearsOfService(StaffProfile p, LocalDate today) {
        LocalDate start = p.getDateOfFirstAppointment() != null ? p.getDateOfFirstAppointment() : p.getDateOfHire();
        if (start == null || start.isAfter(today)) return 0;
        return Period.between(start, today).getYears();
    }

    static int monthsOnList(HousingApplication a, LocalDate today) {
        if (a.getAppliedOn() == null || a.getAppliedOn().isAfter(today)) return 0;
        return (int) ChronoUnit.MONTHS.between(a.getAppliedOn(), today);
    }

    // ---- housing officer: allocation ----

    @Transactional(readOnly = true)
    public List<AllocationResponse> listAllocations() {
        return allocations.findAllByOrderByOccupiedOnDescIdDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public AllocationResponse allocate(AllocateRequest req, User actor) {
        HousingUnit unit = findUnit(req.unitId());
        if (unit.getStatus() != UnitStatus.VACANT || allocations.findFirstByUnitAndVacatedOnIsNull(unit).isPresent()) {
            throw new IllegalArgumentException("Only a vacant unit can be allocated (this one is "
                    + unit.getStatus().name().toLowerCase().replace('_', ' ') + ")");
        }
        HousingApplication app = findApplication(req.applicationId());
        if (app.getStatus() != ApplicationStatus.WAITING) {
            throw new IllegalArgumentException("This application is no longer on the waiting list");
        }
        StaffProfile staff = app.getStaffProfile();
        if (!unit.eligible(staff.getGradeLevel())) {
            throw new IllegalArgumentException(staffName(staff) + " (grade level "
                    + (staff.getGradeLevel() == null ? "not recorded" : staff.getGradeLevel())
                    + ") is not eligible for this unit, which is for " + gradeRange(unit));
        }
        if (allocations.findFirstByStaffProfileAndVacatedOnIsNull(staff).isPresent()) {
            throw new IllegalArgumentException(staffName(staff) + " already occupies university quarters");
        }
        if (req.occupiedOn().isAfter(today().plusDays(90))) {
            throw new IllegalArgumentException("The date of occupation is too far in the future");
        }
        HousingAllocation a = HousingAllocation.builder().unit(unit).staffProfile(staff).application(app)
                .occupiedOn(req.occupiedOn()).inventoryNote(blankToNull(req.inventoryNote()))
                .allocatedBy(actor.getUsername()).build();
        a.setCreatedBy(actor.getUsername());
        HousingAllocation saved = allocations.save(a);
        unit.setStatus(UnitStatus.ALLOCATED);
        unit.setUpdatedBy(actor.getUsername());
        unit.setUpdatedAt(Instant.now());
        units.save(unit);
        close(app, ApplicationStatus.ALLOCATED, "Allocated " + unit.address(), actor);
        applications.save(app);
        notifyStaff(staff, "You have been allocated " + unit.address() + " from " + req.occupiedOn()
                + ". Rent of ₦" + money(unit.getMonthlyRent()) + " a month will be deducted through payroll.", "/my-housing");
        return toResponse(saved);
    }

    @Transactional
    public AllocationResponse vacate(Long allocationId, VacateRequest req, User actor) {
        HousingAllocation a = findAllocation(allocationId);
        if (!a.isCurrent()) throw new IllegalArgumentException("This occupant has already vacated");
        if (req.vacatedOn().isBefore(a.getOccupiedOn())) {
            throw new IllegalArgumentException("The vacating date cannot be before the date of occupation");
        }
        UnitStatus next = req.unitStatus() == null ? UnitStatus.VACANT : req.unitStatus();
        if (next != UnitStatus.VACANT && next != UnitStatus.UNDER_REPAIR) {
            throw new IllegalArgumentException("After vacating, a unit is either vacant or under repair");
        }
        a.setVacatedOn(req.vacatedOn());
        a.setVacateCondition(req.condition().trim());
        a.setDamagesCharge(req.damagesCharge() == null || req.damagesCharge().signum() == 0 ? null
                : req.damagesCharge().setScale(2, RoundingMode.HALF_UP));
        a.setVacatedBy(actor.getUsername());
        a.setUpdatedBy(actor.getUsername());
        a.setUpdatedAt(Instant.now());
        HousingAllocation saved = allocations.save(a);
        HousingUnit unit = a.getUnit();
        unit.setStatus(next);
        unit.setUpdatedBy(actor.getUsername());
        unit.setUpdatedAt(Instant.now());
        units.save(unit);
        notifyStaff(a.getStaffProfile(), "Your vacating of " + unit.address() + " on " + req.vacatedOn()
                + " has been recorded. Rent deductions stop from that month."
                + (saved.getDamagesCharge() == null ? "" : " A damages charge of ₦" + money(saved.getDamagesCharge()) + " was recorded."),
                "/my-housing");
        return toResponse(saved);
    }

    // ---- housing officer: maintenance ----

    @Transactional(readOnly = true)
    public List<MaintenanceResponse> listMaintenance() {
        return maintenance.findAllByOrderByCreatedAtDescIdDesc().stream().map(this::toResponse).toList();
    }

    @Transactional
    public MaintenanceResponse updateMaintenance(Long id, MaintenanceUpdate req, User actor) {
        MaintenanceRequest r = findRequest(id);
        if (r.getStatus() == MaintenanceStatus.DONE && req.status() != MaintenanceStatus.DONE) {
            throw new IllegalArgumentException("This repair is already done");
        }
        if (req.status() == MaintenanceStatus.SCHEDULED && req.scheduledFor() == null) {
            throw new IllegalArgumentException("Enter the date the repair is scheduled for");
        }
        MaintenanceStatus before = r.getStatus();
        r.setStatus(req.status());
        if (req.scheduledFor() != null) r.setScheduledFor(req.scheduledFor());
        if (req.note() != null) r.setOfficerNote(blankToNull(req.note()));
        if (req.status() == MaintenanceStatus.DONE && r.getCompletedOn() == null) r.setCompletedOn(today());
        r.setUpdatedBy(actor.getUsername());
        r.setUpdatedAt(Instant.now());
        MaintenanceRequest saved = maintenance.save(r);
        String what = r.getCategory().name().toLowerCase().replace('_', ' ') + " repair at " + r.getAllocation().getUnit().address();
        String message = switch (req.status()) {
            case SCHEDULED -> "Your " + what + " is scheduled for " + r.getScheduledFor() + ".";
            case DONE -> "Your " + what + " has been marked done.";
            case REPORTED -> "Your " + what + " has been updated.";
        };
        if (before != req.status() || req.note() != null) {
            notifyStaff(r.getAllocation().getStaffProfile(),
                    message + (saved.getOfficerNote() == null ? "" : " Note: " + saved.getOfficerNote()), "/my-housing");
        }
        return toResponse(saved);
    }

    // ---- summary and dashboard ----

    @Transactional(readOnly = true)
    public Summary summary() {
        List<HousingUnit> all = units.findAll();
        Map<UnitStatus, Long> by = all.stream().collect(Collectors.groupingBy(HousingUnit::getStatus, Collectors.counting()));
        int vacant = by.getOrDefault(UnitStatus.VACANT, 0L).intValue();
        int allocated = by.getOrDefault(UnitStatus.ALLOCATED, 0L).intValue();
        int repair = by.getOrDefault(UnitStatus.UNDER_REPAIR, 0L).intValue();
        int condemned = by.getOrDefault(UnitStatus.CONDEMNED, 0L).intValue();
        int usable = all.size() - condemned;
        BigDecimal roll = all.stream().filter(u -> u.getStatus() == UnitStatus.ALLOCATED)
                .map(HousingUnit::getMonthlyRent).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(all.size(), vacant, allocated, repair, condemned,
                usable == 0 ? 0 : Math.round(allocated * 100f / usable),
                (int) applications.countByStatus(ApplicationStatus.WAITING),
                (int) (maintenance.countByStatus(MaintenanceStatus.REPORTED) + maintenance.countByStatus(MaintenanceStatus.SCHEDULED)),
                roll);
    }

    public List<PendingAction> pendingActions(User user, Set<String> authorities) {
        List<PendingAction> out = new ArrayList<>();
        if (authorities.contains("HOUSING_MANAGE")) {
            long reported = maintenance.countByStatus(MaintenanceStatus.REPORTED);
            if (reported > 0) out.add(PendingAction.queue("Housing", "Maintenance requests to schedule", "/housing", reported));
            if (applications.countByStatus(ApplicationStatus.WAITING) > 0) {
                long vacant = units.findByStatus(UnitStatus.VACANT).size();
                if (vacant > 0) out.add(PendingAction.queue("Housing", "Vacant quarters with staff on the waiting list", "/housing", vacant));
            }
        }
        return out;
    }

    // ---- helpers ----

    private Map<Long, HousingAllocation> currentByUnit() {
        return allocations.findByVacatedOnIsNull().stream()
                .collect(Collectors.toMap(a -> a.getUnit().getId(), Function.identity(), (a, b) -> a));
    }

    private void apply(HousingUnit u, UnitRequest req) {
        if (req.minGrade() != null && req.maxGrade() != null && req.minGrade() > req.maxGrade()) {
            throw new IllegalArgumentException("The lowest eligible grade cannot be above the highest");
        }
        u.setEstate(req.estate().trim());
        u.setBlock(blankToNull(req.block()));
        u.setUnitNumber(req.unitNumber().trim());
        u.setUnitType(req.unitType());
        u.setMinGrade(req.minGrade());
        u.setMaxGrade(req.maxGrade());
        u.setMonthlyRent(req.monthlyRent().setScale(2, RoundingMode.HALF_UP));
        u.setNotes(blankToNull(req.notes()));
    }

    private void checkUnique(HousingUnit u, Long id) {
        boolean clash = units.findAll().stream().anyMatch(o -> !o.getId().equals(id)
                && o.getEstate().equalsIgnoreCase(u.getEstate())
                && Objects.toString(o.getBlock(), "").equalsIgnoreCase(Objects.toString(u.getBlock(), ""))
                && o.getUnitNumber().equalsIgnoreCase(u.getUnitNumber()));
        if (clash) throw new IllegalArgumentException(u.address() + " is already in the register");
    }

    private void close(HousingApplication app, ApplicationStatus status, String note, User actor) {
        app.setStatus(status);
        app.setClosedOn(today());
        app.setClosedNote(note);
        app.setUpdatedBy(actor.getUsername());
        app.setUpdatedAt(Instant.now());
    }

    private void notifyStaff(StaffProfile staff, String message, String link) {
        if (staff.getUser() != null) notifications.notify(staff.getUser(), message, link);
    }

    static String gradeRange(HousingUnit u) {
        if (u.getMinGrade() == null && u.getMaxGrade() == null) return "any grade";
        if (u.getMaxGrade() == null) return "grade level " + u.getMinGrade() + " and above";
        if (u.getMinGrade() == null) return "grade level " + u.getMaxGrade() + " and below";
        return "grade levels " + u.getMinGrade() + " to " + u.getMaxGrade();
    }

    static String staffName(StaffProfile s) {
        User u = s.getUser();
        if (u == null) return s.getStaffNumber();
        String name = (Objects.toString(u.getFirstName(), "") + " " + Objects.toString(u.getLastName(), "")).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String money(BigDecimal v) {
        return String.format("%,.2f", v);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private StaffProfile myProfile(User user) {
        return staffProfiles.findByUser(user).orElseThrow(() -> new NoSuchElementException("You have no staff record"));
    }

    private HousingUnit findUnit(Long id) {
        return units.findById(id).orElseThrow(() -> new NoSuchElementException("Housing unit not found"));
    }

    private HousingApplication findApplication(Long id) {
        return applications.findById(id).orElseThrow(() -> new NoSuchElementException("Housing application not found"));
    }

    private HousingAllocation findAllocation(Long id) {
        return allocations.findById(id).orElseThrow(() -> new NoSuchElementException("Allocation not found"));
    }

    private MaintenanceRequest findRequest(Long id) {
        return maintenance.findById(id).orElseThrow(() -> new NoSuchElementException("Maintenance request not found"));
    }

    // ---- mapping ----

    private UnitResponse toResponse(HousingUnit u, HousingAllocation open) {
        Occupant occupant = open == null ? null : new Occupant(open.getId(), open.getStaffProfile().getId(),
                staffName(open.getStaffProfile()), open.getStaffProfile().getStaffNumber(), open.getOccupiedOn());
        return new UnitResponse(u.getId(), u.getEstate(), u.getBlock(), u.getUnitNumber(), u.address(), u.getUnitType(),
                u.getMinGrade(), u.getMaxGrade(), u.getMonthlyRent(), u.getStatus(), u.getNotes(), occupant);
    }

    private ApplicationResponse toResponse(HousingApplication a) {
        return new ApplicationResponse(a.getId(), a.getStatus(), a.getPreferredType(), a.getPreferredEstate(), a.getReason(),
                a.getAppliedOn(), a.getClosedOn(), a.getClosedNote());
    }

    private AllocationResponse toResponse(HousingAllocation a) {
        HousingUnit u = a.getUnit();
        StaffProfile s = a.getStaffProfile();
        return new AllocationResponse(a.getId(), u.getId(), u.address(), u.getUnitType(), u.getMonthlyRent(), s.getId(),
                staffName(s), s.getStaffNumber(), a.getOccupiedOn(), a.getInventoryNote(), a.getAllocatedBy(),
                a.getVacatedOn(), a.getVacateCondition(), a.getDamagesCharge(), a.getVacatedBy());
    }

    private MaintenanceResponse toResponse(MaintenanceRequest r) {
        HousingAllocation a = r.getAllocation();
        StaffProfile s = a.getStaffProfile();
        return new MaintenanceResponse(r.getId(), a.getId(), a.getUnit().address(), s.getId(), staffName(s), s.getStaffNumber(),
                r.getCategory(), r.getDescription(), r.getUrgency(), r.getPhoto() != null, r.getStatus(), r.getScheduledFor(),
                r.getOfficerNote(), r.getCompletedOn(), r.getCreatedAt());
    }
}
