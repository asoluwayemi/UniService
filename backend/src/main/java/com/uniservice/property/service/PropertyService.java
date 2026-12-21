package com.uniservice.property.service;

import com.uniservice.auth.entity.User;
import com.uniservice.notification.service.NotificationService;
import com.uniservice.org.entity.OrgUnit;
import com.uniservice.org.entity.OrgUnitStatus;
import com.uniservice.org.repository.OrgUnitRepository;
import com.uniservice.property.dto.PropertyDtos.*;
import com.uniservice.property.entity.*;
import com.uniservice.property.repository.PropertyAssignmentRepository;
import com.uniservice.property.repository.PropertyItemRepository;
import com.uniservice.staff.entity.EmploymentStatus;
import com.uniservice.staff.entity.StaffProfile;
import com.uniservice.staff.repository.StaffProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PropertyService {

    /** Statuses HR can set by editing an item; ISSUED only comes from issuing it to someone. */
    private static final Set<PropertyStatus> EDITABLE = EnumSet.of(
            PropertyStatus.IN_STORE, PropertyStatus.UNDER_REPAIR, PropertyStatus.LOST, PropertyStatus.DISPOSED);
    private static final Set<PropertyStatus> RETURN_OUTCOMES = EnumSet.of(
            PropertyStatus.IN_STORE, PropertyStatus.UNDER_REPAIR, PropertyStatus.LOST);

    private final PropertyItemRepository items;
    private final PropertyAssignmentRepository assignments;
    private final StaffProfileRepository staffProfiles;
    private final OrgUnitRepository orgUnits;
    private final NotificationService notifications;
    private final Clock clock;

    // ---- staff ----

    /** Everything the staff member has been issued, items still held first. */
    @Transactional(readOnly = true)
    public List<AssignmentResponse> mine(User user) {
        return staffProfiles.findByUser(user)
                .map(me -> sortHeldFirst(assignments.findByStaffProfileOrderByIssuedOnDescIdDesc(me)))
                .orElse(List.of());
    }

    // ---- HR: register ----

    @Transactional(readOnly = true)
    public List<ItemResponse> list() {
        Map<Long, PropertyAssignment> open = assignments.findByReturnedOnIsNull().stream()
                .collect(Collectors.toMap(a -> a.getItem().getId(), Function.identity(), (a, b) -> a));
        return items.findAllByOrderByTagNumberAsc().stream().map(i -> toResponse(i, open.get(i.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public ItemResponse get(Long id) {
        PropertyItem item = findItem(id);
        return toResponse(item, assignments.findFirstByItemAndReturnedOnIsNull(item).orElse(null));
    }

    @Transactional(readOnly = true)
    public Options options() {
        List<StaffOption> staff = staffProfiles.findByEmploymentStatusNot(EmploymentStatus.SEPARATED).stream()
                .map(s -> new StaffOption(s.getId(), staffName(s), s.getStaffNumber(),
                        s.getOrgUnit() == null ? null : s.getOrgUnit().getName()))
                .sorted(Comparator.comparing(StaffOption::staffName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<UnitOption> units = orgUnits.findByStatus(OrgUnitStatus.ACTIVE).stream()
                .map(u -> new UnitOption(u.getId(), u.getName()))
                .sorted(Comparator.comparing(UnitOption::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new Options(staff, units);
    }

    @Transactional
    public ItemResponse create(ItemRequest req, User actor) {
        String tag = req.tagNumber().trim();
        if (items.existsByTagNumberIgnoreCase(tag)) {
            throw new IllegalArgumentException("Another item already has tag " + tag);
        }
        PropertyStatus status = req.status() == null ? PropertyStatus.IN_STORE : req.status();
        if (!EDITABLE.contains(status)) {
            throw new IllegalArgumentException("Add the item first, then issue it to a staff member");
        }
        PropertyItem item = new PropertyItem();
        apply(item, req);
        item.setStatus(status);
        item.setCreatedBy(actor.getUsername());
        item.setUpdatedBy(actor.getUsername());
        return toResponse(items.save(item), null);
    }

    @Transactional
    public ItemResponse update(Long id, ItemRequest req, User actor) {
        PropertyItem item = findItem(id);
        String tag = req.tagNumber().trim();
        if (items.existsByTagNumberIgnoreCaseAndIdNot(tag, id)) {
            throw new IllegalArgumentException("Another item already has tag " + tag);
        }
        PropertyStatus status = req.status() == null ? item.getStatus() : req.status();
        if (status != item.getStatus()) {
            if (item.getStatus() == PropertyStatus.ISSUED) {
                throw new IllegalArgumentException("This item is with a staff member; record its return first");
            }
            if (!EDITABLE.contains(status)) {
                throw new IllegalArgumentException("Use Issue to give the item to a staff member");
            }
        }
        apply(item, req);
        item.setStatus(status);
        item.setUpdatedBy(actor.getUsername());
        item.setUpdatedAt(Instant.now());
        PropertyItem saved = items.save(item);
        return toResponse(saved, assignments.findFirstByItemAndReturnedOnIsNull(saved).orElse(null));
    }

    /** Removes an item entered by mistake. Anything that was ever issued keeps its history: dispose of it instead. */
    @Transactional
    public void delete(Long id) {
        PropertyItem item = findItem(id);
        if (assignments.existsByItem(item)) {
            throw new IllegalArgumentException("This item has an issue history; mark it disposed instead of deleting it");
        }
        items.delete(item);
    }

    // ---- HR: issue and return ----

    @Transactional
    public AssignmentResponse issue(Long itemId, IssueRequest req, User actor) {
        PropertyItem item = findItem(itemId);
        if (item.getStatus() != PropertyStatus.IN_STORE) {
            throw new IllegalArgumentException("Only an item in store can be issued (this one is "
                    + label(item.getStatus()) + ")");
        }
        StaffProfile staff = staffProfiles.findById(req.staffProfileId())
                .orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        if (staff.getEmploymentStatus() == EmploymentStatus.SEPARATED) {
            throw new IllegalArgumentException("This staff member has left the university");
        }
        LocalDate today = LocalDate.now(clock);
        if (req.issuedOn().isAfter(today)) {
            throw new IllegalArgumentException("The issue date cannot be in the future");
        }
        if (req.expectedReturnOn() != null && req.expectedReturnOn().isBefore(req.issuedOn())) {
            throw new IllegalArgumentException("The expected return date cannot be before the issue date");
        }
        PropertyAssignment a = PropertyAssignment.builder().item(item).staffProfile(staff)
                .issuedOn(req.issuedOn()).conditionOut(req.conditionOut()).expectedReturnOn(req.expectedReturnOn())
                .issueNotes(blankToNull(req.notes())).issuedBy(actorName(actor)).build();
        a.setCreatedBy(actor.getUsername());
        a.setUpdatedBy(actor.getUsername());
        PropertyAssignment saved = assignments.save(a);

        item.setStatus(PropertyStatus.ISSUED);
        item.setCondition(req.conditionOut());
        item.setUpdatedBy(actor.getUsername());
        item.setUpdatedAt(Instant.now());
        items.save(item);

        if (staff.getUser() != null) {
            notifications.notify(staff.getUser(), "You have been issued " + item.getName() + " (tag " + item.getTagNumber() + ")"
                    + (req.expectedReturnOn() == null ? "." : ", to be returned by " + req.expectedReturnOn() + "."), "/my-property");
        }
        return toResponse(saved);
    }

    @Transactional
    public AssignmentResponse recordReturn(Long itemId, ReturnRequest req, User actor) {
        PropertyItem item = findItem(itemId);
        PropertyAssignment a = assignments.findFirstByItemAndReturnedOnIsNull(item)
                .orElseThrow(() -> new IllegalArgumentException("This item is not out with anyone"));
        PropertyStatus outcome = req.outcome() == null ? PropertyStatus.IN_STORE : req.outcome();
        if (!RETURN_OUTCOMES.contains(outcome)) {
            throw new IllegalArgumentException("After a return the item goes back to store, for repair, or is recorded lost");
        }
        if (outcome != PropertyStatus.LOST && req.conditionIn() == null) {
            throw new IllegalArgumentException("Record the condition the item came back in");
        }
        if (req.returnedOn().isBefore(a.getIssuedOn())) {
            throw new IllegalArgumentException("The return date cannot be before the issue date (" + a.getIssuedOn() + ")");
        }
        if (req.returnedOn().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("The return date cannot be in the future");
        }
        a.setReturnedOn(req.returnedOn());
        a.setConditionIn(req.conditionIn());
        a.setReturnOutcome(outcome);
        a.setReturnNotes(blankToNull(req.notes()));
        a.setReceivedBy(actorName(actor));
        a.setUpdatedBy(actor.getUsername());
        a.setUpdatedAt(Instant.now());
        PropertyAssignment saved = assignments.save(a);

        item.setStatus(outcome);
        if (req.conditionIn() != null) item.setCondition(req.conditionIn());
        item.setUpdatedBy(actor.getUsername());
        item.setUpdatedAt(Instant.now());
        items.save(item);
        return toResponse(saved);
    }

    // ---- HR: history ----

    @Transactional(readOnly = true)
    public List<AssignmentResponse> itemHistory(Long itemId) {
        return assignments.findByItemOrderByIssuedOnDescIdDesc(findItem(itemId)).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<AssignmentResponse> staffHistory(Long staffProfileId) {
        StaffProfile staff = staffProfiles.findById(staffProfileId)
                .orElseThrow(() -> new NoSuchElementException("Staff member not found"));
        return sortHeldFirst(assignments.findByStaffProfileOrderByIssuedOnDescIdDesc(staff));
    }

    // ---- helpers ----

    private List<AssignmentResponse> sortHeldFirst(List<PropertyAssignment> list) {
        List<AssignmentResponse> held = new ArrayList<>();
        List<AssignmentResponse> past = new ArrayList<>();
        for (PropertyAssignment a : list) (a.isOpen() ? held : past).add(toResponse(a));
        held.addAll(past);
        return held;
    }

    private void apply(PropertyItem item, ItemRequest req) {
        if (req.purchaseDate() != null && req.purchaseDate().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("The purchase date cannot be in the future");
        }
        OrgUnit unit = req.orgUnitId() == null ? null : orgUnits.findById(req.orgUnitId())
                .orElseThrow(() -> new IllegalArgumentException("Unit not found"));
        item.setTagNumber(req.tagNumber().trim());
        item.setName(req.name().trim());
        item.setCategory(req.category());
        item.setSerialNumber(blankToNull(req.serialNumber()));
        item.setDescription(blankToNull(req.description()));
        item.setCondition(req.condition());
        item.setLocation(blankToNull(req.location()));
        item.setOrgUnit(unit);
        item.setPurchaseDate(req.purchaseDate());
        item.setPurchaseValue(req.purchaseValue());
    }

    private PropertyItem findItem(Long id) {
        return items.findById(id).orElseThrow(() -> new NoSuchElementException("Property item not found"));
    }

    private boolean overdue(PropertyAssignment a) {
        return a.isOpen() && a.getExpectedReturnOn() != null && a.getExpectedReturnOn().isBefore(LocalDate.now(clock));
    }

    private ItemResponse toResponse(PropertyItem i, PropertyAssignment open) {
        HolderSummary holder = open == null ? null : new HolderSummary(open.getId(), open.getStaffProfile().getId(),
                staffName(open.getStaffProfile()), open.getStaffProfile().getStaffNumber(), open.getIssuedOn(),
                open.getExpectedReturnOn(), overdue(open));
        return new ItemResponse(i.getId(), i.getTagNumber(), i.getName(), i.getCategory(), i.getSerialNumber(),
                i.getDescription(), i.getCondition(), i.getLocation(),
                i.getOrgUnit() == null ? null : i.getOrgUnit().getId(), i.getOrgUnit() == null ? null : i.getOrgUnit().getName(),
                i.getPurchaseDate(), i.getPurchaseValue(), i.getStatus(), holder);
    }

    private AssignmentResponse toResponse(PropertyAssignment a) {
        PropertyItem i = a.getItem();
        StaffProfile s = a.getStaffProfile();
        return new AssignmentResponse(a.getId(), i.getId(), i.getTagNumber(), i.getName(), i.getCategory(),
                i.getSerialNumber(), s.getId(), staffName(s), s.getStaffNumber(), a.getIssuedOn(), a.getConditionOut(),
                a.getExpectedReturnOn(), a.getIssueNotes(), a.getIssuedBy(), a.getReturnedOn(), a.getConditionIn(),
                a.getReturnOutcome(), a.getReturnNotes(), a.getReceivedBy(), overdue(a));
    }

    /** "Dell Latitude 5420 (tag UNI-LT-0012)": how an item appears on the exit clearance. */
    public static String describe(PropertyItem i) {
        return i.getName() + " (tag " + i.getTagNumber() + ")";
    }

    static String staffName(StaffProfile s) {
        return s.getUser() == null ? s.getStaffNumber() : actorName(s.getUser());
    }

    static String actorName(User u) {
        String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " "
                + (u.getLastName() == null ? "" : u.getLastName())).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static String label(PropertyStatus s) {
        return s.name().toLowerCase().replace('_', ' ');
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
